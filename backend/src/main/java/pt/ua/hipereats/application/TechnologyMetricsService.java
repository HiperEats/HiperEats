package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.TechnologyMetrics;
import pt.ua.hipereats.application.port.in.TechnologyMetricsQuery;
import pt.ua.hipereats.application.port.out.PlatformMetricsSource;
import pt.ua.hipereats.domain.metrics.MetricReading;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/** Reads the current value of every SLO from the platform metrics (HE-485). */
@Service
public class TechnologyMetricsService implements TechnologyMetricsQuery {

    private final PlatformMetricsSource source;
    private final Clock clock;

    public TechnologyMetricsService(PlatformMetricsSource source, Clock clock) {
        this.source = source;
        this.clock = clock;
    }

    @Override
    public TechnologyMetrics technologyMetrics() {
        OffsetDateTime measuredAt = OffsetDateTime.now(clock);
        List<PlatformSlo> slos = List.of(PlatformSlo.values());
        Map<PlatformSlo, OptionalDouble> values = source.current(slos);
        List<MetricReading> readings = slos.stream()
                .map(slo -> MetricReading.of(slo, values.getOrDefault(slo, OptionalDouble.empty())))
                .toList();
        return new TechnologyMetrics(measuredAt, PlatformMetricsSource.WINDOW_MINUTES, readings);
    }
}
