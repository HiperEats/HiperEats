package pt.ua.hipereats;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * What the operator needs to assign a maintenance ticket (HE-202): the tickets, and the active
 * technicians to assign them to, through the REST API on the whole application and a real PostgreSQL.
 */
@IntegrationTest
class MaintenanceTicketListIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    private JdbcTemplate jdbc;
    private FleetTestData data;
    private long storeId;

    /** "Bearer ..." of an operator, the role that sees the tickets and the technicians. */
    private String operator;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new FleetTestData(dataSource);
        storeId = data.createStore(10);
        UserAccount account = accounts.create("operator-" + UUID.randomUUID() + "@example.test", Role.OPERATOR);
        operator = "Bearer " + accounts.tokenOf(account);
    }

    /** An open low-battery ticket of a scooter at the store, as the end of a use leaves it (HE-34). */
    private long openTicket() {
        String code = data.addScooter(storeId, ScooterState.MAINTENANCE);
        return jdbc.queryForObject("""
                INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at, due_at)
                VALUES (?, 'LOW_BATTERY', 'OPEN', now(), now() + INTERVAL '2 hours') RETURNING id
                """, Long.class, code);
    }

    private UserAccount technician() {
        return accounts.create("technician-" + UUID.randomUUID() + "@example.test", Role.TECHNICIAN, storeId);
    }

    @Test
    @Requirement("HE-202")
    void whenAnOperatorListsTheTickets_thenTheTicketIsThereWithItsStatus() {
        long ticket = openTicket();

        client.get()
                .uri("/api/v1/maintenance-tickets")
                .header("Authorization", operator)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[?(@.id == %d)].status".formatted(ticket))
                .isEqualTo(List.of("OPEN"));
    }

    @Test
    @Requirement("HE-202")
    void whenACourierListsTheTickets_thenForbidden() {
        UserAccount courier = accounts.create("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER, storeId);

        client.get()
                .uri("/api/v1/maintenance-tickets")
                .header("Authorization", "Bearer " + accounts.tokenOf(courier))
                .exchange()
                .expectStatus()
                .isForbidden()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    /** An open ticket assigned to the technician with this id, as an operator assigns it (HE-202). */
    private long assignedTicket(long technicianId) {
        long ticket = openTicket();
        jdbc.update(
                "UPDATE maintenance_tickets SET status = 'ASSIGNED', technician_id = ? WHERE id = ?",
                technicianId,
                ticket);
        return ticket;
    }

    /** A ticket resolved after it was assigned to the technician with this id (HE-203). */
    private long resolvedTicket(long technicianId) {
        long ticket = assignedTicket(technicianId);
        jdbc.update("UPDATE maintenance_tickets SET status = 'RESOLVED', resolved_at = now() WHERE id = ?", ticket);
        return ticket;
    }

    @Test
    @Requirement("HE-203")
    void whenATechnicianListsTheTickets_thenEveryOpenTicketIsThereAndOnlyTheirOwnOrUnassignedAreClosable() {
        UserAccount technician = technician();
        UserAccount otherTechnician = technician();
        long unassigned = openTicket();
        long ownOpen = assignedTicket(technician.id());
        long ownResolved = resolvedTicket(technician.id());
        long someoneElses = assignedTicket(otherTechnician.id());

        client.get()
                .uri("/api/v1/maintenance-tickets")
                .header("Authorization", "Bearer " + accounts.tokenOf(technician))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[?(@.id == %d)].status".formatted(unassigned))
                .isEqualTo(List.of("OPEN"))
                .jsonPath("$[?(@.id == %d)].status".formatted(ownOpen))
                .isEqualTo(List.of("ASSIGNED"))
                .jsonPath("$[?(@.id == %d)]".formatted(ownResolved))
                .isEmpty()
                .jsonPath("$[?(@.id == %d)].closable".formatted(unassigned))
                .isEqualTo(List.of(true))
                .jsonPath("$[?(@.id == %d)].closable".formatted(ownOpen))
                .isEqualTo(List.of(true))
                .jsonPath("$[?(@.id == %d)].status".formatted(someoneElses))
                .isEqualTo(List.of("ASSIGNED"))
                .jsonPath("$[?(@.id == %d)].closable".formatted(someoneElses))
                .isEqualTo(List.of(false));
    }

    @Test
    @Requirement("HE-202")
    void whenAnOperatorListsTheTechnicians_thenTheActiveTechnicianIsThere() {
        UserAccount active = technician();

        client.get()
                .uri("/api/v1/technicians")
                .header("Authorization", operator)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[?(@.id == %d)].email".formatted(active.id()))
                .isEqualTo(List.of(active.email()));
    }

    @Test
    @Requirement("HE-202")
    void whenATechnicianIsDeactivated_thenTheListLeavesThemOut() {
        UserAccount deactivated = technician();
        jdbc.update("UPDATE user_accounts SET active = false WHERE id = ?", deactivated.id());

        client.get()
                .uri("/api/v1/technicians")
                .header("Authorization", operator)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[?(@.id == %d)]".formatted(deactivated.id()))
                .isEmpty();
    }

    @Test
    @Requirement("HE-202")
    void whenAnOperatorListsTheTechnicians_thenCouriersAndOperatorsAreLeftOut() {
        UserAccount courier = accounts.create("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER, storeId);
        UserAccount anOperator = accounts.create("operator-" + UUID.randomUUID() + "@example.test", Role.OPERATOR);

        client.get()
                .uri("/api/v1/technicians")
                .header("Authorization", operator)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[?(@.id == %d)]".formatted(courier.id()))
                .isEmpty()
                .jsonPath("$[?(@.id == %d)]".formatted(anOperator.id()))
                .isEmpty();
    }

    @Test
    @Requirement("HE-202")
    void whenACourierListsTheTechnicians_thenForbidden() {
        UserAccount courier = accounts.create("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER, storeId);

        client.get()
                .uri("/api/v1/technicians")
                .header("Authorization", "Bearer " + accounts.tokenOf(courier))
                .exchange()
                .expectStatus()
                .isForbidden()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }
}
