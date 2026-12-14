package pt.ua.hipereats.application;

/** The platform metrics (Prometheus, HE-478) cannot be read right now (HE-485). */
public class PlatformMetricsUnavailableException extends RuntimeException {

    public PlatformMetricsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
