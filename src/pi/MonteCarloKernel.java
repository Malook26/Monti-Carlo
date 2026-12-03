package pi;

import java.util.random.RandomGenerator;

/**
 * The Monte Carlo inner loop, shared by the sequential and parallel estimators so both run
 * exactly the same arithmetic.
 *
 * <p>Sample (x, y) uniformly in the unit square [0,1) x [0,1). The quarter circle x^2 + y^2 <= 1
 * has area pi/4 and the square has area 1, so P(inside) = pi/4 and pi ~= 4 * inside / N.
 */
final class MonteCarloKernel {

    private MonteCarloKernel() {
    }

    /** Samples {@code samples} points with {@code rng} and returns how many landed inside. */
    static long countInside(long samples, RandomGenerator rng) {
        long inside = 0;
        for (long i = 0; i < samples; i++) {
            double x = rng.nextDouble();
            double y = rng.nextDouble();
            if (x * x + y * y <= 1.0) {
                inside++;
            }
        }
        return inside;
    }
}
