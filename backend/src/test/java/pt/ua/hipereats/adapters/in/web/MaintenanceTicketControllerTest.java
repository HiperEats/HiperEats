package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pt.ua.hipereats.application.port.in.AssignTicketUseCase;
import pt.ua.hipereats.application.port.in.CloseTicketUseCase;
import pt.ua.hipereats.application.port.in.ClosedTicket;
import pt.ua.hipereats.application.port.in.OpenTicket;
import pt.ua.hipereats.application.port.in.OpenTicketsQuery;
import pt.ua.hipereats.application.port.in.SendToMaintenanceUseCase;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaStatus;
import pt.ua.hipereats.domain.maintenance.TicketAlreadyResolvedException;
import pt.ua.hipereats.domain.maintenance.TicketClosingForbiddenException;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/**
 * /api/v1/maintenance-tickets: POST, an operator sends a scooter to maintenance (HE-200); GET, the open
 * tickets by SLA deadline (HE-62).
 */
@WebMvcTest(MaintenanceTicketController.class)
@Import(SecurityConfiguration.class)
class MaintenanceTicketControllerTest {

    private static final String TICKETS = "/api/v1/maintenance-tickets";
    private static final String REASON = "Brake lever is loose";
    private static final String BODY = body(REASON);

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private SendToMaintenanceUseCase sendToMaintenance;

    @MockitoBean
    private AssignTicketUseCase assignTicket;

    /** The closing of a ticket (HE-203), not tested here: the controller needs the bean to start. */
    @MockitoBean
    private CloseTicketUseCase closeTicket;

    @MockitoBean
    private OpenTicketsQuery openTickets;

    private static String body(String reason) {
        return """
                {"scooterCode": "AV-01", "reason": "%s"}
                """.formatted(reason);
    }

    /** The stored ticket of a scooter sent with this reason. */
    private static MaintenanceTicket ticket(String reason) {
        return new MaintenanceTicket(
                42L,
                "AV-01",
                TicketReason.OPERATOR_REPORT,
                null,
                reason,
                TicketStatus.OPEN,
                Instant.parse("2026-12-10T11:29:00Z"),
                Instant.parse("2026-12-10T13:30:00Z"),
                null,
                null);
    }

    private MvcTestResult post(String body, String role) {
        return mvc.post()
                .uri(TICKETS)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN"})
    void whenAnOperatorOrTechnicianSendsAScooter_then201WithTheTicketAndItsLocation(String role) {
        given(sendToMaintenance.send("AV-01", REASON)).willReturn(ticket(REASON));

        MvcTestResult result = post(BODY, role);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result.getResponse().getHeader("Location")).endsWith("/api/v1/maintenance-tickets/42");
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"id": 42, "scooterCode": "AV-01", "reason": "OPERATOR_REPORT",
                 "description": "Brake lever is loose", "status": "OPEN",
                 "openedAt": "2026-12-10T11:29:00Z", "dueAt": "2026-12-10T13:30:00Z",
                 "technicianId": null}
                """);
    }

    @Test
    @Requirement("HE-200")
    void whenTheReasonHasTheMaximumLengthBetweenSpaces_thenItIsSentWithoutTheSpaces() {
        String longest = "x".repeat(500);
        given(sendToMaintenance.send("AV-01", longest)).willReturn(ticket(longest));

        MvcTestResult result = post(body("  " + longest + "  "), "OPERATOR");

        assertThat(result).hasStatus(HttpStatus.CREATED);
    }

    private static Stream<String> invalidBodies() {
        return Stream.of("""
                {"reason": "Brake lever is loose"}
                """, """
                {"scooterCode": "  ", "reason": "Brake lever is loose"}
                """, """
                {"scooterCode": "AV-01"}
                """, body(""), body("   "), body("x".repeat(501)));
    }

    /** Characters that show nothing: no-break space, zero-width space and byte order mark. */
    @ParameterizedTest
    @Requirement("HE-200")
    @ValueSource(strings = {"\\u00A0", "\\u200B", "\\uFEFF", " \\u00A0\\u200B "})
    void whenTheReasonHasNoVisibleCharacter_then400AndNothingIsSent(String reason) {
        MvcTestResult result = post(body(reason), "OPERATOR");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(sendToMaintenance).should(never()).send(any(), any());
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("A reason with the character NUL, which PostgreSQL cannot store, is refused")
    void whenTheReasonHasTheCharacterNul_then400AndNothingIsSent() {
        MvcTestResult result = post(body("Brake\\u0000lever"), "OPERATOR");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(sendToMaintenance).should(never()).send(any(), any());
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @MethodSource("invalidBodies")
    void whenTheScooterOrTheReasonIsMissingOrInvalid_then400AndNothingIsSent(String body) {
        MvcTestResult result = post(body, "OPERATOR");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(sendToMaintenance).should(never()).send(any(), any());
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @ValueSource(strings = {"COURIER", "CHAIN_MANAGER", "ADMIN"})
    void whenUserIsNotAnOperatorOrTechnician_then403(String role) {
        MvcTestResult result = post(BODY, role);

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(sendToMaintenance).should(never()).send(any(), any());
    }

    @Test
    @Requirement("HE-200")
    void whenNoToken_then401() {
        assertThat(mvc.post()
                        .uri(TICKETS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY)
                        .exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @Requirement("HE-200")
    void whenScooterDoesNotExist_then404SaysSo() {
        given(sendToMaintenance.send("AV-01", REASON)).willThrow(new ScooterNotFoundException("AV-01"));

        MvcTestResult result = post(BODY, "OPERATOR");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Scooter AV-01 does not exist");
    }

    @Test
    @Requirement("HE-200")
    void whenScooterIsNotAvailable_then409SaysSo() {
        given(sendToMaintenance.send("AV-01", REASON))
                .willThrow(
                        new ScooterStateChangeRefusedException("AV-01", ScooterState.IN_USE, ScooterState.MAINTENANCE));

        MvcTestResult result = post(BODY, "OPERATOR");

        assertThat(result).hasStatus(HttpStatus.CONFLICT).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("Scooter AV-01 cannot go from IN_USE to MAINTENANCE");
    }

    @Test
    @Requirement("HE-203")
    void whenTheTicketIsClosedWithADamage_then200WithTheDamageChargeAndItsStatus() {
        Charge charge = Charge.damage(42L, new BigDecimal("600.00"), Instant.parse("2026-12-10T11:30:00Z"))
                .paid("pi_test_123")
                .withId(7L);
        given(closeTicket.close(anyLong(), any(), any()))
                .willReturn(new ClosedTicket(ticket(REASON), Optional.of(charge)));

        MvcTestResult result = patch("{\"status\": \"RESOLVED\", \"damage\": \"NEGLIGENCE\"}", "TECHNICIAN");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.damageCharge.amount").isEqualTo(600.0);
        assertThat(result).bodyJson().extractingPath("$.damageCharge.status").isEqualTo("PAID");
    }

    @Test
    @Requirement("HE-202")
    void whenATechnicianAssignsATicket_then403AndNothingIsAssigned() {
        MvcTestResult result = patch("{\"technicianId\": 8}", "TECHNICIAN");

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(assignTicket).should(never()).assign(anyLong(), anyLong());
    }

    @ParameterizedTest
    @Requirement("HE-203")
    @MethodSource("invalidClosings")
    void whenTheBodyNamesNoActionOrMoreThanOne_then400AndNothingIsChanged(String body) {
        MvcTestResult result = patch(body, "OPERATOR");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        then(assignTicket).should(never()).assign(anyLong(), anyLong());
        then(closeTicket).should(never()).close(anyLong(), any(), any());
    }

    static Stream<String> invalidClosings() {
        return Stream.of(
                "{\"technicianId\": 8, \"status\": \"RESOLVED\"}",
                "{\"status\": \"ASSIGNED\"}",
                "{}",
                "{\"status\": \"RESOLVED\", \"damage\": \"STOLEN\"}");
    }

    @Test
    @Requirement("HE-203")
    void whenATechnicianWhoIsNotAllowedCloses_then403() {
        given(closeTicket.close(anyLong(), any(), any())).willThrow(new TicketClosingForbiddenException(42L));

        MvcTestResult result = patch("{\"status\": \"RESOLVED\"}", "TECHNICIAN");

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    @Requirement("HE-203")
    void whenTheTicketIsAlreadyResolved_then409() {
        given(closeTicket.close(anyLong(), any(), any())).willThrow(new TicketAlreadyResolvedException(42L));

        MvcTestResult result = patch("{\"status\": \"RESOLVED\"}", "OPERATOR");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    private MvcTestResult patch(String body, String role) {
        return mvc.patch()
                .uri(TICKETS + "/42")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private MvcTestResult list(String role) {
        return mvc.get()
                .uri(TICKETS)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)))
                .exchange();
    }

    @ParameterizedTest
    @Requirement("HE-62")
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN"})
    void whenAnOperatorOrTechnicianListsTheTickets_then200WithEachTicketInTheOrderOfTheQuery(String role) {
        MaintenanceTicket fault = MaintenanceTicket.fault(
                        "AV-02",
                        "BRAKE",
                        Instant.parse("2026-12-10T12:00:00Z"),
                        Instant.parse("2026-12-10T14:00:00Z"),
                        7L)
                .withId(43L)
                .assignTo(8L);
        given(openTickets.openTickets(any()))
                .willReturn(List.of(
                        new OpenTicket(fault, "Aveiro", "Tiago", SlaStatus.AT_RISK, false, new BigDecimal("600.00")),
                        new OpenTicket(
                                ticket(REASON), "Ílhavo", null, SlaStatus.ON_TIME, true, new BigDecimal("900.00"))));

        MvcTestResult result = list(role);

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                [{"id": 43, "scooterCode": "AV-02", "storeName": "Aveiro", "reason": "FAULT", "faultCode": "BRAKE",
                  "description": null, "status": "ASSIGNED", "openedAt": "2026-12-10T12:00:00Z",
                  "dueAt": "2026-12-10T14:00:00Z", "slaStatus": "AT_RISK",
                  "technicianId": 8, "technicianName": "Tiago", "closable": false, "chargeIfDamaged": 600.00},
                 {"id": 42, "scooterCode": "AV-01", "storeName": "Ílhavo", "reason": "OPERATOR_REPORT",
                  "faultCode": null, "description": "Brake lever is loose", "status": "OPEN",
                  "openedAt": "2026-12-10T11:29:00Z", "dueAt": "2026-12-10T13:30:00Z", "slaStatus": "ON_TIME",
                  "technicianId": null, "technicianName": null, "closable": true, "chargeIfDamaged": 900.00}]
                """);
    }

    @ParameterizedTest
    @Requirement("HE-62")
    @ValueSource(strings = {"COURIER", "CHAIN_MANAGER", "ADMIN"})
    void whenAnotherRoleListsTheTickets_then403(String role) {
        assertThat(list(role)).hasStatus(HttpStatus.FORBIDDEN);
        then(openTickets).should(never()).openTickets(any());
    }

    @Test
    @Requirement("HE-62")
    void whenTheTicketsAreListedWithoutAToken_then401() {
        assertThat(mvc.get().uri(TICKETS).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
