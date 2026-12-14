package pt.ua.hipereats.domain.metrics;

/**
 * What a technology-facing metric measures (HE-485), and the unit the page shows it in. Prometheus
 * measures durations in seconds and the server errors as a fraction of the requests.
 */
public enum MetricKind {
    /** p95 of the time to answer the requests of a flow. */
    LATENCY("ms", 1000),
    /** The share of the requests of the API answered with a server error (5xx); refusals (4xx) do not count. */
    SERVER_ERRORS("%", 100),
    /** p95 of the time from a telemetry reading to the update of the scooter state. */
    TELEMETRY_LAG("s", 1);

    private final String unit;
    private final double perMeasuredUnit;

    MetricKind(String unit, double perMeasuredUnit) {
        this.unit = unit;
        this.perMeasuredUnit = perMeasuredUnit;
    }

    public String unit() {
        return unit;
    }

    /** From the unit Prometheus measures in to the unit of the page. */
    double fromMeasured(double measured) {
        return measured * perMeasuredUnit;
    }
}
