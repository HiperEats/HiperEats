package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.BusinessKpiQuery;
import pt.ua.hipereats.application.port.in.StoreKpis;
import pt.ua.hipereats.domain.report.BusinessKpis;
import pt.ua.hipereats.domain.report.InvalidReportPeriodException;

/** The business KPIs of each store (HE-484): only the chain manager and the admin see them. */
@WebMvcTest(ReportController.class)
@Import({SecurityConfiguration.class, ActiveAccountTokenValidator.class})
class ReportControllerTest {

    private static final String NOVEMBER = "/api/v1/reports/usage?from=2026-11-01&to=2026-11-30";

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AccountStatusQuery accountStatus;

    @MockitoBean
    private BusinessKpiQuery kpis;

    private static JwtRequestPostProcessor userWith(String role) {
        return jwt().jwt(token -> token.claim("email", "user@example.test"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-484")
    void whenTheChainManagerOrTheAdminAsksForTheKpis_thenEachStoreIsListedWithItsKpis(String role) {
        given(kpis.kpisOf(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)))
                .willReturn(List.of(new StoreKpis(
                        1L,
                        "Aveiro",
                        new BusinessKpis(
                                45, new BigDecimal("1.50"), new BigDecimal("3.13"), new BigDecimal("87.50"), 95))));

        assertThat(mvc.get().uri(NOVEMBER).with(userWith(role)).exchange())
                .as("KPIs asked by %s", role)
                .hasStatusOk()
                .bodyJson()
                .isStrictlyEqualTo("""
                        [{
                          "storeId": 1,
                          "storeName": "Aveiro",
                          "from": "2026-11-01",
                          "to": "2026-11-30",
                          "uses": 45,
                          "usesPerDay": 1.50,
                          "utilizationPercent": 3.13,
                          "slaCompliancePercent": 87.50,
                          "averageTimeToRepairMinutes": 95
                        }]
                        """);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "OPERATOR"})
    @Requirement("HE-484")
    void whenAnotherRoleAsksForTheKpis_thenItIsForbidden(String role) {
        assertThat(mvc.get().uri(NOVEMBER).with(userWith(role)).exchange())
                .as("KPIs asked by %s", role)
                .hasStatus(HttpStatus.FORBIDDEN);
        then(kpis).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-484")
    void whenNoTokenIsSent_thenTheKpisAreNotShown() {
        assertThat(mvc.get().uri(NOVEMBER).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        then(kpis).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-484")
    void whenThePeriodEndsBeforeItStarts_thenTheRequestIsInvalid() {
        given(kpis.kpisOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 1)))
                .willThrow(new InvalidReportPeriodException("The period ends before it starts"));

        assertThat(mvc.get()
                        .uri("/api/v1/reports/usage?from=2026-11-30&to=2026-11-01")
                        .with(userWith("CHAIN_MANAGER"))
                        .exchange())
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    @Requirement("HE-484")
    void whenThePeriodIsMissingOrNotADate_thenTheRequestIsInvalid() {
        assertThat(mvc.get()
                        .uri("/api/v1/reports/usage?from=2026-11-01")
                        .with(userWith("CHAIN_MANAGER"))
                        .exchange())
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(mvc.get()
                        .uri("/api/v1/reports/usage?from=November&to=2026-11-30")
                        .with(userWith("CHAIN_MANAGER"))
                        .exchange())
                .hasStatus(HttpStatus.BAD_REQUEST);
        then(kpis).shouldHaveNoInteractions();
    }
}
