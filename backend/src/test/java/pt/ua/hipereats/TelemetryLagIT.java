package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * SLO2 (HE-478): the lag between a telemetry reading and the update of the scooter state, as
 * Prometheus reads it. The values are compared with those before the test, because the metrics are
 * shared by every test of the application context.
 */
@IntegrationTest
class TelemetryLagIT {

    private static final String COUNT = "hipereats_telemetry_lag_seconds_count";
    private static final String SUM = "hipereats_telemetry_lag_seconds_sum";
    private static final String WITHIN_SLO = "hipereats_telemetry_lag_seconds_bucket{le=\"5.0\"}";

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private RecordTelemetryUseCase recordTelemetry;

    @Autowired
    private TestClock clock;

    @BeforeEach
    void fixTheClock() {
        clock.setTimeOfToday(LocalTime.NOON);
    }

    @AfterEach
    void backToTheRealTime() {
        clock.reset();
    }

    @Test
    @DisplayName("SLO2: the lag is the time from the reading to the update of the scooter state")
    void whenAReadingUpdatesTheScooterState_thenItsLagIsMeasured() {
        double countBefore = metric(COUNT);
        double sumBefore = metric(SUM);

        recordTelemetry.record(readingTaken("LAG-01", Duration.ofSeconds(3)));

        assertThat(metric(COUNT) - countBefore).isEqualTo(1);
        assertThat(metric(SUM) - sumBefore).isEqualTo(3, within(0.001));
    }

    @Test
    @DisplayName("SLO2: a lag of 5 s is counted up to the limit, one of 5.001 s is not")
    void whenTheLagIsAroundTheLimit_thenOnlyTheOneWithinItIsCountedInTheBucketOfTheSlo() {
        double countBefore = metric(COUNT);
        double withinBefore = metric(WITHIN_SLO);

        recordTelemetry.record(readingTaken("LAG-02", Duration.ofMillis(5_000)));
        recordTelemetry.record(readingTaken("LAG-03", Duration.ofMillis(5_001)));

        assertThat(metric(COUNT) - countBefore).isEqualTo(2);
        assertThat(metric(WITHIN_SLO) - withinBefore).isEqualTo(1);
    }

    @Test
    @DisplayName("SLO2: a scooter clock slightly ahead of the platform gives a lag of zero")
    void whenTheReadingIsDatedAheadOfThePlatformClock_thenItsLagIsZero() {
        double countBefore = metric(COUNT);
        double sumBefore = metric(SUM);

        recordTelemetry.record(readingTaken("LAG-04", Duration.ofSeconds(-10)));

        assertThat(metric(COUNT) - countBefore).isEqualTo(1);
        assertThat(metric(SUM) - sumBefore).isEqualTo(0, within(0.001));
    }

    @Test
    @DisplayName("SLO2: a reading that does not update the scooter state has no lag")
    void whenAReadingIsIgnored_thenItsLagIsNotMeasured() {
        recordTelemetry.record(readingTaken("LAG-05", Duration.ofSeconds(1)));
        double countBefore = metric(COUNT);

        recordTelemetry.record(readingTaken("LAG-05", Duration.ofSeconds(8)));

        assertThat(countBefore).isPositive();
        assertThat(metric(COUNT)).isEqualTo(countBefore);
    }

    private TelemetryReading readingTaken(String scooterCode, Duration ago) {
        OffsetDateTime timestamp = clock.instant().minus(ago).atOffset(ZoneOffset.UTC);
        return new TelemetryReading(scooterCode, timestamp, 80, 40.6405, -8.6538, true, null);
    }

    /** The current value of a metric, or 0 while nothing was measured. */
    private double metric(String name) {
        String body = RestTestClient.bindToServer()
                .baseUrl("http://localhost:" + managementPort)
                .build()
                .get()
                .uri("/actuator/prometheus")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
        return body.lines()
                .filter(line -> line.startsWith(name + " "))
                .mapToDouble(line -> Double.parseDouble(line.substring(name.length() + 1)))
                .findFirst()
                .orElse(0);
    }
}
