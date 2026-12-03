package pi;

import java.util.Objects;
import java.util.SplittableRandom;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/** Baseline: samples all N points on the calling thread. Ignores numThreads/tasksPerThread. */
public final class SequentialPiEstimator implements PiEstimator {

    @Override
    public EstimationResult estimate(SimulationConfig config) {
        Objects.requireNonNull(config, "config");
        RandomGenerator rng = config.isSeeded()
                ? new SplittableRandom(config.seed())
                : ThreadLocalRandom.current();

        long start = System.nanoTime();
        long inside = MonteCarloKernel.countInside(config.totalPoints(), rng);
        long elapsed = System.nanoTime() - start;

        return new EstimationResult(name(), config.totalPoints(), inside, 1, 1, elapsed);
    }

    @Override
    public String name() {
        return "sequential";
    }
}
