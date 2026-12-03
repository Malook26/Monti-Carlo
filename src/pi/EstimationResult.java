package pi;

/**
 * Outcome of one estimation run.
 *
 * @param estimator    name of the estimator that produced it
 * @param totalPoints  N, the number of sampled points
 * @param insidePoints number of points that fell inside the quarter circle
 * @param threads      threads used (1 for sequential)
 * @param tasks        Callable tasks used (1 for sequential)
 * @param elapsedNanos wall-clock time of the estimation, in nanoseconds
 */
public record EstimationResult(String estimator, long totalPoints, long insidePoints,
                               int threads, int tasks, long elapsedNanos) {

    public EstimationResult {
        if (insidePoints < 0 || insidePoints > totalPoints) {
            throw new IllegalArgumentException(
                    "insidePoints must be in [0, totalPoints]: " + insidePoints + " / " + totalPoints);
        }
    }

    /** pi_est = 4 * inside / N (computed in double, counts kept in long to avoid overflow). */
    public double pi() {
        return 4.0 * insidePoints / totalPoints;
    }

    /** |pi_est - Math.PI| */
    public double absoluteError() {
        return Math.abs(pi() - Math.PI);
    }

    /**
     * Estimated standard error of pi_est. Each point is a Bernoulli trial with p = pi/4, so
     * Var(pi_est) = 16 p (1 - p) / N and SE = 4 * sqrt(p (1 - p) / N) ~= 1.642 / sqrt(N).
     */
    public double standardError() {
        double p = (double) insidePoints / totalPoints;
        return 4.0 * Math.sqrt(p * (1.0 - p) / totalPoints);
    }

    public double elapsedMillis() {
        return elapsedNanos / 1_000_000.0;
    }

    /** Theoretical standard error for N points, using the true p = pi/4. */
    public static double theoreticalStandardError(long n) {
        double p = Math.PI / 4.0;
        return 4.0 * Math.sqrt(p * (1.0 - p) / n);
    }

    @Override
    public String toString() {
        return String.format("%-10s N=%,d threads=%d tasks=%d pi=%.8f |err|=%.2e SE=%.2e time=%.2f ms",
                estimator, totalPoints, threads, tasks, pi(), absoluteError(), standardError(), elapsedMillis());
    }
}
