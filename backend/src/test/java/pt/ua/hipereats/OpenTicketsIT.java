package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * The open tickets by SLA deadline (HE-62), on the whole application and a real PostgreSQL: which tickets
 * are listed, with their store and technician. The database is shared, so each test looks only at the
 * tickets of its own store.
 */
@IntegrationTest
class OpenTicketsIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestClock clock;

    private FleetTestData data;
    private JdbcClient jdbc;
    private String storeName;
    private long store;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        storeName = "Store " + UUID.randomUUID();
        store = data.createStore(storeName, 10);
        clock.setTimeOfToday(LocalTime.of(13, 30));
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    private static String email(String name) {
        return name + "-" + UUID.randomUUID() + "@example.test";
    }

    private Instant at(LocalTime time) {
        return clock.today().atTime(time).atZone(LISBON).toInstant();
    }

    /** A ticket of a new scooter at the store, due at this time of today; gives back its scooter. */
    private String ticket(String status, LocalTime due, Long technicianId) {
        String code = data.addScooter(store, ScooterState.MAINTENANCE);
        jdbc.sql("INSERT INTO maintenance_tickets"
                        + " (scooter_code, reason, fault_code, status, opened_at, due_at, technician_id)"
                        + " VALUES (:code, 'FAULT', 'BRAKE', :status, :opened, :due, :technician)")
                .param("code", code)
                .param("status", status)
                .param("opened", Timestamp.from(at(LocalTime.of(8, 0))))
                .param("due", Timestamp.from(at(due)))
                .param("technician", technicianId)
                .update();
        return code;
    }

    /** The listed tickets of the store of the test, in the order of the answer. */
    private List<Listed> listed() {
        String token = accounts.tokenOf(accounts.create(email("operator"), Role.OPERATOR));
        Listed[] all = client.get()
                .uri("/api/v1/maintenance-tickets")
                .header("Authorization", "Bearer " + token)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(Listed[].class)
                .getResponseBody();
        return Arrays.stream(all)
                .filter(ticket -> ticket.storeName().equals(storeName))
                .toList();
    }

    @Test
    @Requirement("HE-62")
    @DisplayName("BR9, BR16: the stored tickets are listed by deadline, with their mark")
    void whenSeveralTicketsAreStored_thenTheyAreListedByDeadlineWithTheirMark() {
        String onTime = ticket("OPEN", LocalTime.of(16, 0), null);
        String breached = ticket("OPEN", LocalTime.of(13, 29), null);
        String atRisk = ticket("OPEN", LocalTime.of(14, 0), null);

        assertThat(listed())
                .extracting(Listed::scooterCode, Listed::slaStatus)
                .containsExactly(tuple(breached, "BREACHED"), tuple(atRisk, "AT_RISK"), tuple(onTime, "ON_TIME"));
    }

    @Test
    @Requirement("HE-62")
    void whenATicketIsAssigned_thenItIsStillListedWithItsTechnician() {
        UserAccount technician = accounts.create(email("technician"), Role.TECHNICIAN, store);
        String code = ticket("ASSIGNED", LocalTime.of(16, 0), technician.id());

        assertThat(listed())
                .containsExactly(new Listed(
                        code, storeName, "FAULT", "BRAKE", "ASSIGNED", "ON_TIME", technician.id(), "Test user"));
    }

    @Test
    @Requirement("HE-62")
    void whenTheTechnicianHasNoName_thenTheirEmailIsListed() {
        UserAccount technician = accounts.create(email("technician"), Role.TECHNICIAN);
        ticket("ASSIGNED", LocalTime.of(16, 0), technician.id());

        assertThat(listed()).extracting(Listed::technicianName).containsExactly(technician.email());
    }

    @Test
    @Requirement("HE-62")
    void whenATicketHasNoTechnician_thenItIsListedWithoutOne() {
        String code = ticket("OPEN", LocalTime.of(16, 0), null);

        assertThat(listed())
                .containsExactly(new Listed(code, storeName, "FAULT", "BRAKE", "OPEN", "ON_TIME", null, null));
    }

    @Test
    @Requirement("HE-62")
    void whenATicketIsResolved_thenItIsNotListed() {
        ticket("RESOLVED", LocalTime.of(13, 0), null);
        String open = ticket("OPEN", LocalTime.of(16, 0), null);

        assertThat(listed()).extracting(Listed::scooterCode).containsExactly(open);
    }

    private record Listed(
            String scooterCode,
            String storeName,
            String reason,
            String faultCode,
            String status,
            String slaStatus,
            Long technicianId,
            String technicianName) {}
}
