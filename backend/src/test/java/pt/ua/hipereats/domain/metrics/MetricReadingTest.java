package pt.ua.hipereats.domain.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Arrays;
import java.util.OptionalDouble;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A technology-facing metric against its SLO (HE-485): the value Prometheus measured, in the unit the
 * page shows, rounded as the page shows it, and whether it is above the limit of {@code docs/slos.md}.
 */
class MetricReadingTest {

    @Test
    @Requirement("HE-485")
    void whenALatencyIsMeasuredInSeconds_thenItIsShownInMilliseconds() {
        MetricReading reading = MetricReading.of(PlatformSlo.START_USE, OptionalDouble.of(0.62));

        assertThat(reading.value()).isEqualTo(620.0);
        assertThat(reading.slo().kind().unit()).isEqualTo("ms");
    }

    @Test
    @Requirement("HE-485")
    void whenTheServerErrorsAreMeasuredAsAFraction_thenTheyAreShownAsAPercentage() {
        MetricReading reading = MetricReading.of(PlatformSlo.API_SERVER_ERRORS, OptionalDouble.of(0.012));

        assertThat(reading.value()).isEqualTo(1.2);
        assertThat(reading.slo().kind().unit()).isEqualTo("%");
    }

    @Test
    @Requirement("HE-485")
    void whenTheTelemetryLagIsMeasuredInSeconds_thenItIsShownInSeconds() {
        MetricReading reading = MetricReading.of(PlatformSlo.TELEMETRY_LAG, OptionalDouble.of(2.5));

        assertThat(reading.value()).isEqualTo(2.5);
        assertThat(reading.slo().kind().unit()).isEqualTo("s");
    }

    @Test
    @Requirement("HE-485")
    void whenAValueHasManyDecimals_thenItIsRoundedToTwo() {
        assertThat(MetricReading.of(PlatformSlo.LOG_IN, OptionalDouble.of(0.123456))
                        .value())
                .isEqualTo(123.46);
    }

    /** The limits of docs/slos.md: p95 < 500 ms (SLO1, SLO7), < 1 s (SLO4, SLO6), < 5 s (SLO2), errors < 1 % (SLO5 to SLO7). */
    @ParameterizedTest(name = "{0} measured {1} is above its SLO: {2}")
    @CsvSource({
        "START_USE,                 0.5,    false",
        "START_USE,                 0.501,  true",
        "RESERVE,                   0.5,    false",
        "RESERVE,                   0.501,  true",
        "END_USE,                   0.5,    false",
        "END_USE,                   0.501,  true",
        "AVAILABLE_SCOOTERS,        0.5,    false",
        "AVAILABLE_SCOOTERS,        0.501,  true",
        "MY_SHIFT,                  0.5,    false",
        "MY_SHIFT,                  0.501,  true",
        "OPERATOR_DASHBOARD,        1.0,    false",
        "OPERATOR_DASHBOARD,        1.001,  true",
        "REPORTS,                   1.0,    false",
        "REPORTS,                   1.001,  true",
        "LOG_IN,                    1.0,    false",
        "LOG_IN,                    1.001,  true",
        "START_USE_ERRORS,          0.01,   false",
        "START_USE_ERRORS,          0.0101, true",
        "RESERVE_ERRORS,            0.01,   false",
        "RESERVE_ERRORS,            0.0101, true",
        "END_USE_ERRORS,            0.01,   false",
        "END_USE_ERRORS,            0.0101, true",
        "LOG_IN_ERRORS,             0.01,   false",
        "LOG_IN_ERRORS,             0.0101, true",
        "AVAILABLE_SCOOTERS_ERRORS, 0.01,   false",
        "AVAILABLE_SCOOTERS_ERRORS, 0.0101, true",
        "MY_SHIFT_ERRORS,           0.01,   false",
        "MY_SHIFT_ERRORS,           0.0101, true",
        "API_SERVER_ERRORS,         0.01,   false",
        "API_SERVER_ERRORS,         0.0101, true",
        "TELEMETRY_LAG,             5.0,    false",
        "TELEMETRY_LAG,             5.01,   true"
    })
    @DisplayName("SLO1 to SLO7: a metric at its limit is within the SLO, just above it is highlighted")
    @Requirement("HE-485")
    void whenAMetricIsAroundTheLimitOfItsSlo_thenOnlyAValueAboveItIsAboveTheSlo(
            PlatformSlo slo, double measured, boolean above) {
        assertThat(MetricReading.of(slo, OptionalDouble.of(measured)).aboveSlo())
                .as("%s measured %s", slo, measured)
                .isEqualTo(above);
    }

    /**
     * The page shows the rounded value, so the highlight follows it: 500.004 ms is shown as 500 ms, within
     * the SLO; and 1 error in 100 requests, which Prometheus divides into 1.0000000000000002 %, is 1 %.
     */
    @ParameterizedTest(name = "{0} measured {1} is shown as {2} and is above its SLO: {3}")
    @CsvSource({
        "START_USE,         0.500004, 500.0,  false",
        "START_USE,         0.50001,  500.01, true",
        "API_SERVER_ERRORS, 0.010000000000000002, 1.0, false"
    })
    @DisplayName("SLO1 and SLO5: the highlight follows the value as the page shows it")
    @Requirement("HE-485")
    void whenAValueIsAtTheLimitOnceRounded_thenItIsWithinTheSlo(
            PlatformSlo slo, double measured, double shown, boolean above) {
        MetricReading reading = MetricReading.of(slo, OptionalDouble.of(measured));

        assertThat(reading.value()).isEqualTo(shown);
        assertThat(reading.aboveSlo()).isEqualTo(above);
    }

    @Test
    @Requirement("HE-485")
    void whenAMetricHasNoValue_thenItHasNoValueAndIsNotAboveItsSlo() {
        MetricReading reading = MetricReading.of(PlatformSlo.START_USE, OptionalDouble.empty());

        assertThat(reading.value()).isNull();
        assertThat(reading.aboveSlo()).isFalse();
    }

    @Test
    @Requirement("HE-485")
    void whenTheLimitsAreRead_thenTheyAreThoseOfTheSlosInTheUnitOfThePage() {
        assertThat(PlatformSlo.START_USE.limit()).isEqualTo(500);
        assertThat(PlatformSlo.LOG_IN.limit()).isEqualTo(1000);
        assertThat(PlatformSlo.OPERATOR_DASHBOARD.limit()).isEqualTo(1000);
        assertThat(PlatformSlo.REPORTS.limit()).isEqualTo(1000);
        assertThat(PlatformSlo.MY_SHIFT.limit()).isEqualTo(500);
        assertThat(PlatformSlo.API_SERVER_ERRORS.limit()).isEqualTo(1);
        assertThat(PlatformSlo.LOG_IN_ERRORS.limit()).isEqualTo(1);
        assertThat(PlatformSlo.TELEMETRY_LAG.limit()).isEqualTo(5);
    }

    /** docs/slos.md: start use SLO5, log in SLO6, available scooters and my shift SLO7 (also for their errors). */
    @Test
    @Requirement("HE-485")
    void whenTheServerErrorsOfEachFlowAreRead_thenEachHasTheSloOfItsFlow() {
        assertThat(PlatformSlo.START_USE_ERRORS.sloId()).isEqualTo("SLO5");
        assertThat(PlatformSlo.LOG_IN_ERRORS.sloId()).isEqualTo("SLO6");
        assertThat(PlatformSlo.AVAILABLE_SCOOTERS_ERRORS.sloId()).isEqualTo("SLO7");
        assertThat(PlatformSlo.MY_SHIFT_ERRORS.sloId()).isEqualTo("SLO7");
        assertThat(Arrays.stream(PlatformSlo.values()).filter(slo -> slo.kind() == MetricKind.SERVER_ERRORS))
                .hasSize(7);
    }
}
