package pi;

/**
 * Immutable parameters for one Monte Carlo run.
 *
 * @param totalPoints    number of random points N to sample (long: N may exceed Integer.MAX_VALUE)
 * @param numThreads     size of the fixed thread pool (ignored by the sequential estimator)
 * @param tasksPerThread how many Callable tasks to create per thread (1 = one chunk per thread;
 *                       larger values give finer granularity / better load balancing)
 * @param seed           base seed for reproducible runs, or {@code null} to use ThreadLocalRandom
 */
public record SimulationConfig(long totalPoints, int numThreads, int tasksPerThread, Long seed) {

    public SimulationConfig {
        if (totalPoints <= 0) {
            throw new IllegalArgumentException("totalPoints must be > 0, got " + totalPoints);
        }
        if (numThreads <= 0) {
            throw new IllegalArgumentException("numThreads must be > 0, got " + numThreads);
        }
        if (tasksPerThread <= 0) {
            throw new IllegalArgumentException("tasksPerThread must be > 0, got " + tasksPerThread);
        }
    }

    /** Unseeded config with one task per thread. */
    public static SimulationConfig of(long totalPoints, int numThreads) {
        return new SimulationConfig(totalPoints, numThreads, 1, null);
    }

    public SimulationConfig withSeed(long newSeed) {
        return new SimulationConfig(totalPoints, numThreads, tasksPerThread, newSeed);
    }

    public SimulationConfig withThreads(int threads) {
        return new SimulationConfig(totalPoints, threads, tasksPerThread, seed);
    }

    public SimulationConfig withTasksPerThread(int tpt) {
        return new SimulationConfig(totalPoints, numThreads, tpt, seed);
    }

    public SimulationConfig withPoints(long points) {
        return new SimulationConfig(points, numThreads, tasksPerThread, seed);
    }

    public boolean isSeeded() {
        return seed != null;
    }

    /** Number of tasks actually submitted: never more tasks than points. */
    public int numTasks() {
        long wanted = (long) numThreads * tasksPerThread;
        return (int) Math.min(wanted, totalPoints);
    }
}
