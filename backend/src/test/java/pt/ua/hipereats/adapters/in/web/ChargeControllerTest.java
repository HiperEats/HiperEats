package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pt.ua.hipereats.application.port.in.ChargeListing;
import pt.ua.hipereats.application.port.in.ListChargesUseCase;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;
import pt.ua.hipereats.domain.charge.ChargeType;

/** /api/v1/charges: GET, the charges to the chain with the scooter and the store of each use (HE-206). */
@WebMvcTest(ChargeController.class)
@Import(SecurityConfiguration.class)
class ChargeControllerTest {

    private static final String CHARGES = "/api/v1/charges";

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private ListChargesUseCase charges;

    private MvcTestResult list(String role) {
        return mvc.get()
                .uri(CHARGES)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)))
                .exchange();
    }

    @ParameterizedTest
    @Requirement("HE-206")
    @ValueSource(strings = {"CHAIN_MANAGER", "ADMIN"})
    void whenAChainManagerOrAnAdminListsTheCharges_then200WithTheScooterAndTheStoreOfEachCharge(String role) {
        given(charges.listCharges())
                .willReturn(List.of(new ChargeListing(
                        new Charge(
                                7L,
                                12L,
                                ChargeType.OVERTIME,
                                new BigDecimal("4.00"),
                                ChargeStatus.PAID,
                                "pi_7",
                                Instant.parse("2026-12-14T10:00:00Z")),
                        "AV-01",
                        "Aveiro")));

        MvcTestResult result = list(role);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                [{"id": 7, "bookingId": 12, "maintenanceTicketId": null, "type": "OVERTIME", "amount": 4.00, "currency": "EUR",
                  "status": "PAID", "chargedTo": "CHAIN", "scooterCode": "AV-01", "storeName": "Aveiro",
                  "createdAt": "2026-12-14T10:00:00Z"}]
                """);
    }

    @ParameterizedTest
    @Requirement("HE-206")
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "OPERATOR"})
    void whenAnotherRoleListsTheCharges_then403(String role) {
        assertThat(list(role)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    @Requirement("HE-206")
    void whenTheChargesAreListedWithoutAToken_then401() {
        assertThat(mvc.get().uri(CHARGES).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
