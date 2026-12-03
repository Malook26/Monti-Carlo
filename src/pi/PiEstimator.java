package pi;

/**
 * Abstraction for any strategy that estimates pi by Monte Carlo sampling.
 *
 * <p>Implementations may hold resources (e.g. a thread pool), so the interface extends
 * {@link AutoCloseable}; use try-with-resources.
 */
public interface PiEstimator extends AutoCloseable {

    /** Runs one estimation with the given configuration and returns the result with timing. */
    EstimationResult estimate(SimulationConfig config);

    /** Short human-readable name used in reports and CSV files. */
    String name();

    /** Releases resources. No-op by default; does not throw checked exceptions. */
    @Override
    default void close() {
    }
}
