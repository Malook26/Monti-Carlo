package pi;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;

/**
 * Parallel estimator built on a fixed thread pool, {@link Callable} tasks and {@link Future}s.
 *
 * <p>Design:
 * <ol>
 *   <li><b>Split</b> - N points are divided into {@code numThreads * tasksPerThread} chunks whose
 *       sizes differ by at most one ({@link #partition}).</li>
 *   <li><b>Independent work</b> - each task owns a private RNG and a private local counter, so
 *       tasks share no mutable state: no locks, no atomics, no contention in the hot loop.</li>
 *   <li><b>Aggregate</b> - the calling thread sums {@code Future.get()} results into a {@code long}.
 *       Only this one thread writes the total, so the reduction is race-free.</li>
 * </ol>
 *
 * <p>RNG strategy: with a seed, a root {@link SplittableRandom} is {@code split()} once per task in
 * submission order, giving statistically independent, reproducible streams regardless of which
 * worker runs which task. Without a seed each task uses {@link ThreadLocalRandom#current()} inside
 * the worker thread. A single shared {@code java.util.Random} is avoided on purpose: its
 * compare-and-set on one seed field would serialise all threads.
 *
 * <p>The pool is created once and reused across calls with the same thread count, so pool start-up
 * is not part of the measured time. Always {@link #close()} the estimator.
 */
public class ParallelPiEstimator implements PiEstimator {

    private ExecutorService pool;
    private int poolSize;
    private boolean closed;

    public ParallelPiEstimator() {
    }

    /** Pre-creates the pool so the first estimate does not pay pool start-up. */
    public ParallelPiEstimator(int threads) {
        poolFor(threads);
    }

    @Override
    public synchronized EstimationResult estimate(SimulationConfig config) {
        Objects.requireNonNull(config, "config");
        if (closed) {
            throw new IllegalStateException("estimator is closed");
        }
        ExecutorService executor = poolFor(config.numThreads());
        int taskCount = config.numTasks();
        long[] chunkSizes = partition(config.totalPoints(), taskCount);
        SplittableRandom root = config.isSeeded() ? new SplittableRandom(config.seed()) : null;

        long start = System.nanoTime();

        List<Future<Long>> futures = new ArrayList<>(taskCount);
        for (long chunk : chunkSizes) {
            SplittableRandom taskRng = (root == null) ? null : root.split();
            futures.add(executor.submit(new SamplingTask(chunk, taskRng)));
        }

        long inside = 0;
        try {
            for (Future<Long> f : futures) {
                inside += f.get();               // blocks until that task is done
            }
        } catch (ExecutionException e) {
            cancelAll(futures);
            throw new EstimationException("a sampling task failed: " + e.getCause(), e.getCause());
        } catch (InterruptedException e) {
            cancelAll(futures);
            Thread.currentThread().interrupt();
            throw new EstimationException("interrupted while waiting for sampling tasks", e);
        }

        long elapsed = System.nanoTime() - start;
        return new EstimationResult(name(), config.totalPoints(), inside,
                config.numThreads(), taskCount, elapsed);
    }

    /**
     * Work done by one task. Protected so tests can inject failures and check that exceptions
     * propagate through {@link Future#get()}.
     */
    protected long simulateChunk(long samples, RandomGenerator rng) {
        return MonteCarloKernel.countInside(samples, rng);
    }

    /** One unit of work: sample {@code samples} points with a task-private RNG. */
    private final class SamplingTask implements Callable<Long> {
        private final long samples;
        private final SplittableRandom seededRng;   // null -> use ThreadLocalRandom

        SamplingTask(long samples, SplittableRandom seededRng) {
            this.samples = samples;
            this.seededRng = seededRng;
        }

        @Override
        public Long call() {
            // ThreadLocalRandom.current() must be called on the worker thread, i.e. here.
            RandomGenerator rng = (seededRng != null) ? seededRng : ThreadLocalRandom.current();
            return simulateChunk(samples, rng);
        }
    }

    /**
     * Splits {@code total} into {@code parts} sizes that differ by at most one and sum to total.
     * Example: total=10, parts=3 -> [4, 3, 3].
     */
    static long[] partition(long total, int parts) {
        if (total <= 0 || parts <= 0 || parts > total) {
            throw new IllegalArgumentException("need 0 < parts <= total, got total=" + total + " parts=" + parts);
        }
        long base = total / parts;
        long remainder = total % parts;
        long[] sizes = new long[parts];
        for (int i = 0; i < parts; i++) {
            sizes[i] = base + (i < remainder ? 1 : 0);
        }
        return sizes;
    }

    private ExecutorService poolFor(int threads) {
        if (pool == null || poolSize != threads) {
            shutdownPool();
            pool = Executors.newFixedThreadPool(threads, new WorkerThreadFactory());
            poolSize = threads;
        }
        return pool;
    }

    private static void cancelAll(List<Future<Long>> futures) {
        for (Future<Long> f : futures) {
            f.cancel(true);
        }
    }

    private void shutdownPool() {
        if (pool == null) {
            return;
        }
        pool.shutdownNow();
        try {
            pool.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        pool = null;
    }

    @Override
    public synchronized void close() {
        closed = true;
        shutdownPool();
    }

    @Override
    public String name() {
        return "parallel";
    }

    /** Named daemon threads, so a forgotten close() never keeps the JVM alive. */
    private static final class WorkerThreadFactory implements ThreadFactory {
        private static final AtomicInteger POOL_IDS = new AtomicInteger();
        private final int poolId = POOL_IDS.incrementAndGet();
        private final AtomicInteger threadIds = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "pi-pool" + poolId + "-worker" + threadIds.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    }
}
