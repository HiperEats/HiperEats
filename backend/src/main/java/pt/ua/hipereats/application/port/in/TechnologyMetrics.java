package pt.ua.hipereats.application.port.in;

import java.time.OffsetDateTime;
import java.util.List;
import pt.ua.hipereats.domain.metrics.MetricReading;

/**
 * The technology-facing metrics of the platform against their SLOs (HE-485).
 *
 * @param measuredAt    when they were read
 * @param windowMinutes how far back each value looks
 * @param readings      one per SLO, in the order of the page
 */
public record TechnologyMetrics(OffsetDateTime measuredAt, int windowMinutes, List<MetricReading> readings) {

    public TechnologyMetrics {
        readings = List.copyOf(readings);
    }
}
