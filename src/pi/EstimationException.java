package pi;

/** Thrown when an estimation cannot complete, e.g. a sampling task failed or was interrupted. */
public class EstimationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EstimationException(String message, Throwable cause) {
        super(message, cause);
    }
}
