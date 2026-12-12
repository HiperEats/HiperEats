package pt.ua.hipereats.application.port.in;

/** HE-485: the chain manager sees API latency, error rate and telemetry lag against their SLOs. */
public interface TechnologyMetricsQuery {

    TechnologyMetrics technologyMetrics();
}
