package pt.ua.hipereats.domain.metrics;

/**
 * The SLOs the chain manager follows on the technology metrics (HE-485), in the order of the page,
 * with the limits of {@code docs/slos.md} (HE-492) in the unit of the page: the p95 latency and the
 * server errors of each critical flow, the server errors of the whole API and the telemetry lag. The
 * alerts of {@code infra/prometheus/slo-alerts.yml} (HE-478) check the same; {@code SloAlertsAgreementTest}
 * fails when the two differ. Change a value in {@code docs/slos.md} first, then in the alerts and here.
 */
public enum PlatformSlo {
    START_USE("SLO1", MetricKind.LATENCY, 500),
    RESERVE("SLO1", MetricKind.LATENCY, 500),
    END_USE("SLO1", MetricKind.LATENCY, 500),
    LOG_IN("SLO6", MetricKind.LATENCY, 1000),
    AVAILABLE_SCOOTERS("SLO7", MetricKind.LATENCY, 500),
    MY_SHIFT("SLO7", MetricKind.LATENCY, 500),
    OPERATOR_DASHBOARD("SLO4", MetricKind.LATENCY, 1000),
    /** Every report of the chain manager (HE-484, HE-485). */
    REPORTS("SLO4", MetricKind.LATENCY, 1000),
    START_USE_ERRORS("SLO5", MetricKind.SERVER_ERRORS, 1),
    RESERVE_ERRORS("SLO5", MetricKind.SERVER_ERRORS, 1),
    END_USE_ERRORS("SLO5", MetricKind.SERVER_ERRORS, 1),
    LOG_IN_ERRORS("SLO6", MetricKind.SERVER_ERRORS, 1),
    AVAILABLE_SCOOTERS_ERRORS("SLO7", MetricKind.SERVER_ERRORS, 1),
    MY_SHIFT_ERRORS("SLO7", MetricKind.SERVER_ERRORS, 1),
    /** Every request of the API, also those that fail before reaching a flow (for example, database down). */
    API_SERVER_ERRORS("SLO5", MetricKind.SERVER_ERRORS, 1),
    TELEMETRY_LAG("SLO2", MetricKind.TELEMETRY_LAG, 5);

    private final String sloId;
    private final MetricKind kind;
    private final double limit;

    PlatformSlo(String sloId, MetricKind kind, double limit) {
        this.sloId = sloId;
        this.kind = kind;
        this.limit = limit;
    }

    /** The id of the SLO in the specification or in {@code docs/slos.md}, such as {@code SLO1}. */
    public String sloId() {
        return sloId;
    }

    public MetricKind kind() {
        return kind;
    }

    /** The highest value that still meets the SLO, in the unit of {@link #kind()}. */
    public double limit() {
        return limit;
    }
}
