package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * An operator assigns an open maintenance ticket to a technician, through the REST API, on the whole
 * application and a real PostgreSQL (HE-202).
 */
@IntegrationTest
class MaintenanceTicketAssignmentIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    private JdbcTemplate jdbc;
    private FleetTestData data;
    private long storeId;

    /** "Bearer ..." of an operator, the role that assigns the tickets. */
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

    private long technician(long atStore) {
        return accounts.create("technician-" + UUID.randomUUID() + "@example.test", Role.TECHNICIAN, atStore)
                .id();
    }

    private ResponseSpec assign(String token, long ticketId, long technicianId) {
        return client.patch()
                .uri("/api/v1/maintenance-tickets/{id}", ticketId)
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"technicianId": %d}
                        """.formatted(technicianId))
                .exchange();
    }

    private String statusOf(long ticketId) {
        return jdbc.queryForObject("SELECT status FROM maintenance_tickets WHERE id = ?", String.class, ticketId);
    }

    @Test
    @Requirement("HE-202")
    void whenOpenTicketIsAssignedToActiveTechnician_thenItIsStoredAssignedToThem() {
        long ticket = openTicket();
        long technician = technician(storeId);

        assign(operator, ticket, technician)
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("ASSIGNED");

        assertThat(statusOf(ticket)).isEqualTo("ASSIGNED");
        assertThat(jdbc.queryForObject(
                        "SELECT technician_id FROM maintenance_tickets WHERE id = ?", Long.class, ticket))
                .isEqualTo(technician);
    }

    @Test
    @Requirement("HE-202")
    void whenTheAccountIsNotATechnician_thenUnprocessableAndTheTicketStaysOpen() {
        long ticket = openTicket();
        long anOperator = accounts.create("operator-" + UUID.randomUUID() + "@example.test", Role.OPERATOR)
                .id();

        assign(operator, ticket, anOperator)
                .expectStatus()
                .isEqualTo(422)
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(statusOf(ticket)).isEqualTo("OPEN");
    }

    @Test
    @Requirement("HE-202")
    void whenTheTechnicianIsDeactivated_thenUnprocessableAndTheTicketStaysOpen() {
        long ticket = openTicket();
        long deactivated = technician(storeId);
        jdbc.update("UPDATE user_accounts SET active = false WHERE id = ?", deactivated);

        assign(operator, ticket, deactivated)
                .expectStatus()
                .isEqualTo(422)
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(statusOf(ticket)).isEqualTo("OPEN");
    }

    @Test
    @Requirement("HE-202")
    void whenTheTechnicianWorksAtAnotherStore_thenTheTicketIsAssignedToThem() {
        long ticket = openTicket();
        long otherStore = data.createStore("Ilhavo-" + UUID.randomUUID(), 10);
        long technician = technician(otherStore);

        assign(operator, ticket, technician).expectStatus().isOk();

        assertThat(statusOf(ticket)).isEqualTo("ASSIGNED");
    }

    @Test
    @Requirement("HE-202")
    void whenTheTicketIsResolved_thenConflictAndItCannotBeReassigned() {
        long ticket = openTicket();
        jdbc.update("UPDATE maintenance_tickets SET status = 'RESOLVED' WHERE id = ?", ticket);

        assign(operator, ticket, technician(storeId))
                .expectStatus()
                .isEqualTo(409)
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(statusOf(ticket)).isEqualTo("RESOLVED");
    }

    @Test
    @Requirement("HE-202")
    void whenTheTicketDoesNotExist_thenNotFound() {
        assign(operator, Long.MAX_VALUE, technician(storeId))
                .expectStatus()
                .isNotFound()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-202")
    void whenACourierAssignsTheTicket_thenForbiddenAndTheTicketStaysOpen() {
        long ticket = openTicket();
        UserAccount courier = accounts.create("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER, storeId);
        String courierToken = "Bearer " + accounts.tokenOf(courier);

        assign(courierToken, ticket, technician(storeId))
                .expectStatus()
                .isForbidden()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(statusOf(ticket)).isEqualTo("OPEN");
    }

    @Test
    @Requirement("HE-202")
    void whenNoTokenIsSent_thenUnauthorized() {
        long ticket = openTicket();

        client.patch()
                .uri("/api/v1/maintenance-tickets/{id}", ticket)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"technicianId": %d}
                        """.formatted(technician(storeId)))
                .exchange()
                .expectStatus()
                .isUnauthorized();
    }

    @Test
    @Requirement("HE-202")
    void whenATechnicianAssignsTheTicket_thenForbiddenAndTheTicketStaysOpen() {
        long ticket = openTicket();
        UserAccount aTechnician =
                accounts.create("technician-" + UUID.randomUUID() + "@example.test", Role.TECHNICIAN, storeId);
        String technicianToken = "Bearer " + accounts.tokenOf(aTechnician);

        assign(technicianToken, ticket, technician(storeId))
                .expectStatus()
                .isForbidden()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(statusOf(ticket)).isEqualTo("OPEN");
    }

    @Test
    @Requirement("HE-202")
    void whenTheBodyHasNoTechnicianId_thenBadRequestAndTheTicketStaysOpen() {
        long ticket = openTicket();

        client.patch()
                .uri("/api/v1/maintenance-tickets/{id}", ticket)
                .header("Authorization", operator)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{}")
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(statusOf(ticket)).isEqualTo("OPEN");
    }

    @Test
    @Requirement("HE-202")
    void whenAnAssignedTicketIsAssignedAgain_thenItIsStoredAssignedToTheNewTechnician() {
        long ticket = openTicket();
        long firstTechnician = technician(storeId);
        long secondTechnician = technician(storeId);
        assign(operator, ticket, firstTechnician).expectStatus().isOk();

        assign(operator, ticket, secondTechnician).expectStatus().isOk();

        assertThat(statusOf(ticket)).isEqualTo("ASSIGNED");
        assertThat(jdbc.queryForObject(
                        "SELECT technician_id FROM maintenance_tickets WHERE id = ?", Long.class, ticket))
                .isEqualTo(secondTechnician);
    }

    @Test
    @Requirement("HE-202")
    void whenTheTicketIsResolvedWhileTheAssignmentWaits_thenConflictAndItStaysResolved() throws Exception {
        long ticket = openTicket();
        long technician = technician(storeId);

        // Another session resolves the ticket and holds its row until it commits.
        try (Connection closing = dataSource.getConnection()) {
            closing.setAutoCommit(false);
            try (PreparedStatement resolve =
                    closing.prepareStatement("UPDATE maintenance_tickets SET status = 'RESOLVED' WHERE id = ?")) {
                resolve.setLong(1, ticket);
                resolve.executeUpdate();
            }
            CompletableFuture<Void> assignment = CompletableFuture.runAsync(
                    () -> assign(operator, ticket, technician).expectStatus().isEqualTo(409));

            waitUntilASessionWaitsForALock();
            closing.commit();

            assignment.get(10, TimeUnit.SECONDS);
        }

        assertThat(statusOf(ticket)).isEqualTo("RESOLVED");
    }

    /** Waits until a database session is blocked by a lock, that is, the assignment reached the ticket row. */
    private void waitUntilASessionWaitsForALock() throws InterruptedException {
        for (int attempt = 0; attempt < 100; attempt++) {
            Integer waiting = jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'", Integer.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("The assignment never waited for the ticket row");
    }
}
