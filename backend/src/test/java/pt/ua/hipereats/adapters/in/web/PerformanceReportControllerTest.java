package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pt.ua.hipereats.application.PlatformMetricsUnavailableException;
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.TechnologyMetrics;
import pt.ua.hipereats.application.port.in.TechnologyMetricsQuery;
import pt.ua.hipereats.domain.metrics.MetricReading;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/** The technology-facing metrics of the platform against their SLOs, for the chain manager (HE-485). */
@WebMvcTest(PerformanceReportController.class)
@Import({SecurityConfiguration.class, ActiveAccountTokenValidator.class})
class PerformanceReportControllerTest {

    private static final String PERFORMANCE = "/api/v1/reports/performance";

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AccountStatusQuery accountStatus;

    @MockitoBean
    private TechnologyMetricsQuery metrics;

    private static JwtRequestPostProcessor userWith(String role) {
        return jwt().jwt(token -> token.claim("email", "user@example.test"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-485")
    void whenTheChainManagerOrAdminAsksForTheMetrics_thenEachOneIsShownWithItsSloAndWhetherItIsAbove(String role) {
        given(metrics.technologyMetrics())
                .willReturn(new TechnologyMetrics(
                        OffsetDateTime.parse("2026-12-12T15:30:00Z"),
                        5,
                        List.of(
                                MetricReading.of(PlatformSlo.START_USE, OptionalDouble.of(0.62)),
                                MetricReading.of(PlatformSlo.START_USE_ERRORS, OptionalDouble.of(0.02)),
                                MetricReading.of(PlatformSlo.API_SERVER_ERRORS, OptionalDouble.of(0.004)),
                                MetricReading.of(PlatformSlo.TELEMETRY_LAG, OptionalDouble.empty()))));

        assertThat(mvc.get().uri(PERFORMANCE).with(userWith(role)).exchange())
                .as("metrics asked by %s", role)
                .hasStatusOk()
                .bodyJson()
                .isStrictlyEqualTo("""
                        {
                          "measuredAt": "2026-12-12T15:30:00Z",
                          "windowMinutes": 5,
                          "metrics": [
                            {"id": "START_USE", "name": "Start a use", "kind": "LATENCY", "slo": "SLO1",
                             "value": 620.0, "unit": "ms", "limit": 500.0, "aboveSlo": true},
                            {"id": "START_USE_ERRORS", "name": "Start a use", "kind": "SERVER_ERRORS",
                             "slo": "SLO5", "value": 2.0, "unit": "%", "limit": 1.0, "aboveSlo": true},
                            {"id": "API_SERVER_ERRORS", "name": "Whole API", "kind": "SERVER_ERRORS",
                             "slo": "SLO5", "value": 0.4, "unit": "%", "limit": 1.0, "aboveSlo": false},
                            {"id": "TELEMETRY_LAG", "name": "Scooter telemetry", "kind": "TELEMETRY_LAG", "slo": "SLO2",
                             "value": null, "unit": "s", "limit": 5.0, "aboveSlo": false}
                          ]
                        }
                        """);
    }

    /** Every SLO of the page has a name, so a new one cannot reach the page without it. */
    @ParameterizedTest
    @EnumSource(PlatformSlo.class)
    @Requirement("HE-485")
    void whenAnySloIsShown_thenItHasAName(PlatformSlo slo) {
        assertThat(PerformanceReportController.nameOf(slo))
                .as("name of %s", slo)
                .isNotBlank();
    }

    /** The OpenAPI document lists every id the page can answer, so a new SLO cannot be left out of it. */
    @Test
    @Requirement("HE-485")
    void whenTheMetricIdsAreDocumented_thenTheyAreEverySloOfThePage() throws NoSuchFieldException {
        Schema id = PerformanceReportController.MetricResponse.class
                .getDeclaredField("id")
                .getAnnotation(Schema.class);

        assertThat(id.allowableValues())
                .containsExactly(
                        Arrays.stream(PlatformSlo.values()).map(Enum::name).toArray(String[]::new));
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "OPERATOR", "TECHNICIAN"})
    @Requirement("HE-485")
    void whenAnotherRoleAsksForTheMetrics_thenItIsForbidden(String role) {
        assertThat(mvc.get().uri(PERFORMANCE).with(userWith(role)).exchange())
                .as("metrics asked by %s", role)
                .hasStatus(HttpStatus.FORBIDDEN);
        then(metrics).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-485")
    void whenNoTokenIsSent_thenTheMetricsAreNotShown() {
        assertThat(mvc.get().uri(PERFORMANCE).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        then(metrics).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-485")
    void whenThePlatformMetricsCannotBeRead_thenTheAnswerIsServiceUnavailableWithAReason() {
        given(metrics.technologyMetrics()).willThrow(new PlatformMetricsUnavailableException("down", null));

        assertThat(mvc.get().uri(PERFORMANCE).with(userWith("CHAIN_MANAGER")).exchange())
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("The platform metrics cannot be read right now. Try again in a few seconds.");
    }
}
