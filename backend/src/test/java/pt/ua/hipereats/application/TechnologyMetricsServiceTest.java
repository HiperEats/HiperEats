package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.TechnologyMetrics;
import pt.ua.hipereats.application.port.out.PlatformMetricsSource;
import pt.ua.hipereats.domain.metrics.MetricReading;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/** The technology-facing metrics of the platform against their SLOs (HE-485). */
class TechnologyMetricsServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final Instant NOW = Instant.parse("2026-12-12T15:30:00Z");

    private final PlatformMetricsSource source = mock(PlatformMetricsSource.class);
    private final TechnologyMetricsService service = new TechnologyMetricsService(source, Clock.fixed(NOW, LISBON));

    @Test
    @Requirement("HE-485")
    void whenTheMetricsAreAskedFor_thenEverySloIsReadAtOnceAndShownInTheOrderOfThePage() {
        given(source.current(anyList())).willReturn(Map.of());

        TechnologyMetrics metrics = service.technologyMetrics();

        then(source).should().current(List.of(PlatformSlo.values()));
        assertThat(metrics.readings()).extracting(MetricReading::slo).containsExactly(PlatformSlo.values());
    }

    @Test
    @Requirement("HE-485")
    void whenASloIsMeasured_thenItsReadingHasTheValueOfThePlatformMetrics() {
        given(source.current(anyList()))
                .willReturn(Map.of(
                        PlatformSlo.START_USE, OptionalDouble.of(0.62), PlatformSlo.RESERVE, OptionalDouble.empty()));

        TechnologyMetrics metrics = service.technologyMetrics();

        MetricReading startUse = metrics.readings().getFirst();
        assertThat(startUse.value()).isEqualTo(620.0);
        assertThat(startUse.aboveSlo()).isTrue();
        assertThat(metrics.readings().get(1).value()).isNull();
    }

    @Test
    @Requirement("HE-485")
    void whenTheSourceLeavesASloOut_thenItHasNoValue() {
        given(source.current(anyList())).willReturn(Map.of());

        assertThat(service.technologyMetrics().readings())
                .allSatisfy(reading -> assertThat(reading.value()).isNull());
    }

    @Test
    @Requirement("HE-485")
    void whenTheMetricsAreAskedFor_thenTheyCarryTheTimeAndTheWindowOfTheMeasure() {
        given(source.current(anyList())).willReturn(Map.of());

        TechnologyMetrics metrics = service.technologyMetrics();

        assertThat(metrics.measuredAt()).isEqualTo(OffsetDateTime.ofInstant(NOW, LISBON));
        assertThat(metrics.windowMinutes()).isEqualTo(5);
    }

    @Test
    @Requirement("HE-485")
    void whenThePlatformMetricsCannotBeRead_thenTheMetricsAreUnavailable() {
        given(source.current(anyList())).willThrow(new PlatformMetricsUnavailableException("down", null));

        assertThatThrownBy(service::technologyMetrics).isInstanceOf(PlatformMetricsUnavailableException.class);
    }
}
