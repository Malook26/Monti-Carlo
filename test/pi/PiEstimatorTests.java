package pi;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Self-contained test suite (no JUnit needed). Run: java -cp out pi.PiEstimatorTests
 *
 * <p>Statistical tolerance: pi_est is approximately normal with SE ~= 1.642/sqrt(N). A correct
 * estimator lands within 5 SE of pi with probability > 99.9999%, so a 5-SE bound practically never
 * fails by chance but does catch counting/aggregation bugs (which shift pi by far more).
 */
public final class PiEstimatorTests {

    private static final double Z_TOLERANCE = 5.0;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        run("config rejects invalid values", PiEstimatorTests::configValidation);
        run("partition sums to N and is balanced", PiEstimatorTests::partitionIsEvenAndExact);
        run("sequential estimate within 5 SE of pi", PiEstimatorTests::sequentialAccuracy);
        run("parallel estimate within 5 SE of pi (1..16 threads)", PiEstimatorTests::parallelAccuracy);
        run("sequential and parallel agree statistically", PiEstimatorTests::sequentialParallelAgree);
        run("every point is counted exactly once (awkward N)", PiEstimatorTests::allPointsCounted);
        run("N smaller than task count", PiEstimatorTests::tinyN);
        run("seeded runs are repeatable", PiEstimatorTests::seededRepeatable);
        run("unseeded mode (ThreadLocalRandom) is accurate", PiEstimatorTests::unseededAccurate);
        run("task exception propagates through Future", PiEstimatorTests::exceptionPropagates);
        run("closed estimator refuses work", PiEstimatorTests::closedEstimator);
        run("pool is resized when thread count changes", PiEstimatorTests::poolResize);

        System.out.printf("%n%d passed, %d failed%n", passed, failures.size());
        failures.forEach(f -> System.out.println("  FAILED: " + f));
        if (!failures.isEmpty()) {
            System.exit(1);
        }
    }

    // ---------------------------------------------------------------- tests

    static void configValidation() {
        expectThrows(IllegalArgumentException.class, () -> SimulationConfig.of(0, 4));
        expectThrows(IllegalArgumentException.class, () -> SimulationConfig.of(-5, 4));
        expectThrows(IllegalArgumentException.class, () -> SimulationConfig.of(100, 0));
        expectThrows(IllegalArgumentException.class, () -> SimulationConfig.of(100, 2).withTasksPerThread(0));
        check(SimulationConfig.of(100, 4).withTasksPerThread(3).numTasks() == 12, "numTasks = threads*tpt");
        check(SimulationConfig.of(5, 4).withTasksPerThread(3).numTasks() == 5, "numTasks capped at N");
    }

    static void partitionIsEvenAndExact() {
        long[][] cases = {{10, 3}, {1_000_003, 7}, {16, 16}, {1, 1}, {5_000_000_000L, 64}};
        for (long[] c : cases) {
            long[] parts = ParallelPiEstimator.partition(c[0], (int) c[1]);
            long sum = 0, min = Long.MAX_VALUE, max = Long.MIN_VALUE;
            for (long p : parts) {
                sum += p;
                min = Math.min(min, p);
                max = Math.max(max, p);
            }
            check(parts.length == c[1], "part count for " + c[0] + "/" + c[1]);
            check(sum == c[0], "sum " + sum + " != " + c[0]);
            check(max - min <= 1, "imbalance > 1 for " + c[0] + "/" + c[1]);
        }
        expectThrows(IllegalArgumentException.class, () -> ParallelPiEstimator.partition(3, 4));
    }

    static void sequentialAccuracy() {
        EstimationResult r = new SequentialPiEstimator().estimate(SimulationConfig.of(10_000_000, 1).withSeed(1));
        assertWithinSE(r);
    }

    static void parallelAccuracy() {
        try (ParallelPiEstimator est = new ParallelPiEstimator()) {
            for (int t : new int[]{1, 2, 3, 4, 8, 16}) {
                assertWithinSE(est.estimate(SimulationConfig.of(10_000_000, t).withSeed(100 + t)));
            }
        }
    }

    static void sequentialParallelAgree() {
        long n = 20_000_000;
        EstimationResult s = new SequentialPiEstimator().estimate(SimulationConfig.of(n, 1).withSeed(7));
        try (ParallelPiEstimator est = new ParallelPiEstimator()) {
            EstimationResult p = est.estimate(SimulationConfig.of(n, 8).withSeed(8));
            // difference of two independent estimates has SE = sqrt(SE1^2 + SE2^2)
            double se = Math.hypot(s.standardError(), p.standardError());
            double z = Math.abs(s.pi() - p.pi()) / se;
            check(z < Z_TOLERANCE, String.format("seq=%.6f par=%.6f z=%.2f", s.pi(), p.pi(), z));
        }
    }

    static void allPointsCounted() {
        // A chunk that is skipped or counted twice would show up in totalPoints or in the estimate.
        try (ParallelPiEstimator est = new ParallelPiEstimator()) {
            for (long n : new long[]{1_000_003, 999_999, 7_777_777}) {
                EstimationResult r = est.estimate(SimulationConfig.of(n, 7).withTasksPerThread(3).withSeed(n));
                check(r.totalPoints() == n, "totalPoints");
                check(r.tasks() == 21, "tasks");
                assertWithinSE(r);
            }
        }
    }

    static void tinyN() {
        try (ParallelPiEstimator est = new ParallelPiEstimator()) {
            EstimationResult r = est.estimate(SimulationConfig.of(3, 8).withSeed(1));
            check(r.tasks() == 3, "tasks should be capped at N=3, was " + r.tasks());
            check(r.insidePoints() >= 0 && r.insidePoints() <= 3, "inside in range");
        }
    }

    static void seededRepeatable() {
        SimulationConfig cfg = SimulationConfig.of(2_000_000, 8).withTasksPerThread(4).withSeed(42);
        try (ParallelPiEstimator est = new ParallelPiEstimator()) {
            long a = est.estimate(cfg).insidePoints();
            long b = est.estimate(cfg).insidePoints();
            check(a == b, "parallel seeded runs differ: " + a + " vs " + b);
        }
        SequentialPiEstimator seq = new SequentialPiEstimator();
        check(seq.estimate(cfg).insidePoints() == seq.estimate(cfg).insidePoints(), "sequential seeded runs differ");
    }

    static void unseededAccurate() {
        assertWithinSE(new SequentialPiEstimator().estimate(SimulationConfig.of(5_000_000, 1)));
        try (ParallelPiEstimator est = new ParallelPiEstimator()) {
            assertWithinSE(est.estimate(SimulationConfig.of(5_000_000, 8)));
        }
    }

    static void exceptionPropagates() {
        ParallelPiEstimator failing = new ParallelPiEstimator() {
            @Override
            protected long simulateChunk(long samples, RandomGenerator rng) {
                throw new IllegalStateException("simulated worker failure");
            }
        };
        try (failing) {
            EstimationException e = expectThrows(EstimationException.class,
                    () -> failing.estimate(SimulationConfig.of(1000, 4).withSeed(1)));
            check(e.getCause() instanceof IllegalStateException, "cause should be the task's exception");
        }
    }

    static void closedEstimator() {
        ParallelPiEstimator est = new ParallelPiEstimator(2);
        est.close();
        expectThrows(IllegalStateException.class, () -> est.estimate(SimulationConfig.of(10, 2)));
    }

    static void poolResize() {
        try (ParallelPiEstimator est = new ParallelPiEstimator(2)) {
            check(est.estimate(SimulationConfig.of(100_000, 2)).threads() == 2, "2 threads");
            check(est.estimate(SimulationConfig.of(100_000, 6)).threads() == 6, "6 threads");
        }
    }

    // ---------------------------------------------------------------- mini framework

    private static void assertWithinSE(EstimationResult r) {
        double z = r.absoluteError() / EstimationResult.theoreticalStandardError(r.totalPoints());
        check(z < Z_TOLERANCE, String.format("pi=%.6f is %.2f SE from Math.PI (%s)", r.pi(), z, r));
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static <T extends Throwable> T expectThrows(Class<T> type, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) {
                return type.cast(t);
            }
            throw new AssertionError("expected " + type.getSimpleName() + " but got " + t, t);
        }
        throw new AssertionError("expected " + type.getSimpleName() + " but nothing was thrown");
    }

    private static void run(String name, Runnable test) {
        try {
            test.run();
            passed++;
            System.out.println("PASS  " + name);
        } catch (Throwable t) {
            failures.add(name + " -> " + t.getMessage());
            System.out.println("FAIL  " + name + " -> " + t.getMessage());
        }
    }
}
