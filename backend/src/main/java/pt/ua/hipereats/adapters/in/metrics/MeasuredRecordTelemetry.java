package pt.ua.hipereats.adapters.in.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.TelemetryService;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Measures the telemetry lag of SLO2 (HE-478): the time from a reading to the update of the scooter
 * state. It stands in front of {@link TelemetryService}, so that the application layer does not
 * depend on the metrics library.
 *
 * <p>Only readings that update the state are measured. The clock of a scooter can be slightly ahead
 * of the platform's; its lag is then zero, because a timer drops negative values.
 */
@Component
@Primary
public class MeasuredRecordTelemetry implements RecordTelemetryUseCase {

    private final TelemetryService telemetry;
    private final Clock clock;
    private final Timer lag;

    public MeasuredRecordTelemetry(TelemetryService telemetry, Clock clock, MeterRegistry metrics) {
        this.telemetry = telemetry;
        this.clock = clock;
        this.lag = Timer.builder("hipereats.telemetry.lag")
                .description("Time from a telemetry reading to the update of the scooter state (SLO2)")
                .register(metrics);
    }

    @Override
    public Result record(TelemetryReading reading) {
        Result result = telemetry.record(reading);
        if (result == Result.RECORDED) {
            Duration elapsed = Duration.between(reading.timestamp().toInstant(), clock.instant());
            lag.record(elapsed.isNegative() ? Duration.ZERO : elapsed);
        }
        return result;
    }
}
