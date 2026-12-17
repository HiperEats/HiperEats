package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.application.port.in.SendToMaintenanceUseCase;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * An operator sends a scooter to maintenance (HE-200), on the whole application and a real PostgreSQL:
 * what is stored, and who wins when the same scooter is booked or sent at the same moment. The
 * database orders two changes of a scooter, so a test with in-memory ports cannot show it.
 */
@IntegrationTest
class MaintenanceTicketIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String REASON = "Brake lever is loose";
    /** Enough rounds for each of the two requests to come first in some of them. */
    private static final int ROUNDS = 10;
    /** The head start of one of the two requests, which alternates between the rounds. */
    private static final long HEAD_START_MS = 10;

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestClock clock;

    @Autowired
    private RecordTelemetryUseCase telemetry;

    @Autowired
    private SendToMaintenanceUseCase sendToMaintenance;

    @Autowired
    private MaintenanceTicketRepository tickets;

    private FleetTestData data;
    private JdbcClient jdbc;
    private long store;
    private String code;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        store = data.createStore(50);
        code = data.addScooter(store, ScooterState.AVAILABLE);
        clock.setTimeOfToday(LocalTime.of(14, 30));
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    private Instant at(LocalTime time) {
        return clock.today().atTime(time).atZone(LISBON).toInstant();
    }

    private UserAccount account(Role role) {
        String email = role.name().toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID() + "@example.test";
        return role == Role.COURIER ? accounts.create(email, role, store) : accounts.create(email, role);
    }

    private int post(String path, String token, Map<String, Object> body) {
        return client.post()
                .uri("/api/v1" + path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange()
                .returnResult(String.class)
                .getStatus()
                .value();
    }

    private int send(String token, String scooter) {
        return post("/maintenance-tickets", token, Map.of("scooterCode", scooter, "reason", REASON));
    }

    private int book(String path, String token, String scooter) {
        return post(
                path,
                token,
                Map.of(
                        "scooterCode",
                        scooter,
                        "orderId",
                        data.addOrderFor(scooter, null, BigDecimal.ONE, clock.instant())));
    }

    private int countTickets(String scooter) {
        return jdbc.sql("SELECT count(*) FROM maintenance_tickets WHERE scooter_code = :code")
                .param("code", scooter)
                .query(Integer.class)
                .single();
    }

    private void insertTicket(String reason, String description) {
        jdbc.sql("INSERT INTO maintenance_tickets (scooter_code, reason, description, status, opened_at, due_at)"
                        + " VALUES (:code, :reason, :description, 'OPEN', :opened, :due)")
                .param("code", code)
                .param("reason", reason)
                .param("description", description)
                .param("opened", Timestamp.from(at(LocalTime.of(14, 30))))
                .param("due", Timestamp.from(at(LocalTime.of(21, 0))))
                .update();
    }

    /** The answers of both requests, sent together but for the head start of one of them. */
    private static List<Integer> race(boolean firstAhead, Callable<Integer> first, Callable<Integer> second)
            throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> firstAnswer = pool.submit(() -> after(go, firstAhead ? 0 : HEAD_START_MS, first));
            Future<Integer> secondAnswer = pool.submit(() -> after(go, firstAhead ? HEAD_START_MS : 0, second));
            go.countDown();
            return List.of(firstAnswer.get(), secondAnswer.get());
        } finally {
            pool.shutdown();
        }
    }

    private static int after(CountDownLatch go, long millis, Callable<Integer> request) throws Exception {
        go.await();
        Thread.sleep(millis);
        return request.call();
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: a scooter sent off-peak is stored with an open ticket, its reason and its deadline")
    void whenAnOperatorSendsAScooter_thenItsTicketIsStoredWithTheReasonAndTheDeadline() {
        int status = send(accounts.tokenOf(account(Role.OPERATOR)), code);

        assertThat(status).isEqualTo(201);
        assertThat(jdbc.sql("SELECT reason, description, status, opened_at, due_at, booking_id"
                                + " FROM maintenance_tickets WHERE scooter_code = :code")
                        .param("code", code)
                        .query((row, number) -> new StoredTicket(
                                row.getString("reason"),
                                row.getString("description"),
                                row.getString("status"),
                                row.getTimestamp("opened_at").toInstant(),
                                row.getTimestamp("due_at").toInstant(),
                                row.getObject("booking_id", Long.class)))
                        .list())
                .containsExactly(new StoredTicket(
                        "OPERATOR_REPORT", REASON, "OPEN", at(LocalTime.of(14, 30)), at(LocalTime.of(21, 0)), null));
        assertThat(data.stateOf(code)).isEqualTo(ScooterState.MAINTENANCE);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the stored ticket that comes back keeps its deadline and its description")
    void whenAnOperatorReportIsSaved_thenWhatComesBackKeepsItsDeadlineAndDescription() {
        Instant due = at(LocalTime.of(21, 0));

        MaintenanceTicket saved =
                tickets.save(MaintenanceTicket.reportedByOperator(code, REASON, at(LocalTime.of(14, 30)), due));

        assertThat(saved.dueAt()).isEqualTo(due);
        assertThat(saved.description()).isEqualTo(REASON);
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @CsvSource({"OPERATOR_REPORT,", "LOW_BATTERY, Brake lever is loose"})
    void whenTheDescriptionDoesNotFitTheReason_thenTheDatabaseRefusesTheTicket(String reason, String description) {
        assertThatThrownBy(() -> insertTicket(reason, description)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Requirement("HE-200")
    void whenTheTicketCannotBeStored_thenTheScooterStaysAvailable() {
        String noTicketOfThisScooter = "no_ticket_of_" + code.replace("-", "_").toLowerCase(Locale.ROOT);
        jdbc.sql("ALTER TABLE maintenance_tickets ADD CONSTRAINT " + noTicketOfThisScooter + " CHECK (scooter_code <> '"
                        + code + "')")
                .update();
        try {
            assertThatThrownBy(() -> sendToMaintenance.send(code, REASON))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining(noTicketOfThisScooter);
            assertThat(data.stateOf(code)).isEqualTo(ScooterState.AVAILABLE);
        } finally {
            jdbc.sql("ALTER TABLE maintenance_tickets DROP CONSTRAINT " + noTicketOfThisScooter)
                    .update();
        }
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @DisplayName("BR8: of an operator who sends a scooter and a courier who books it at once, exactly one wins")
    @CsvSource({"/bookings/reservations, RESERVED", "/bookings, IN_USE"})
    void whenAnOperatorSendsAScooterWhileACourierBooksIt_thenOneWinsAndTheScooterIsAsTheWinnerLeftIt(
            String bookingPath, ScooterState booked) throws Exception {
        String operator = accounts.tokenOf(account(Role.OPERATOR));
        UserAccount courier = account(Role.COURIER);
        String courierToken = accounts.tokenOf(courier);
        data.addShift(courier.id(), at(LocalTime.of(6, 0)), at(LocalTime.of(23, 0)));
        for (int round = 0; round < ROUNDS; round++) {
            String scooter = data.addScooter(store, ScooterState.AVAILABLE);
            telemetry.record(new TelemetryReading(
                    scooter, clock.instant().atOffset(ZoneOffset.UTC), 80, 40.64, -8.65, true, null));

            List<Integer> answers =
                    race(round % 2 == 0, () -> send(operator, scooter), () -> book(bookingPath, courierToken, scooter));

            assertThat(answers).as("round %d", round).containsExactlyInAnyOrder(201, 409);
            boolean sent = answers.getFirst() == 201;
            assertThat(data.stateOf(scooter)).isEqualTo(sent ? ScooterState.MAINTENANCE : booked);
            assertThat(countTickets(scooter)).isEqualTo(sent ? 1 : 0);
            // The courier has no active booking when the next round starts (BR4).
            jdbc.sql("DELETE FROM bookings WHERE courier_id = :courier")
                    .param("courier", courier.id())
                    .update();
        }
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR8: a scooter sent to maintenance twice at once gets one ticket")
    void whenAScooterIsSentTwiceAtOnce_thenItGetsOneTicket() throws Exception {
        String operator = accounts.tokenOf(account(Role.OPERATOR));
        String technician = accounts.tokenOf(account(Role.TECHNICIAN));
        for (int round = 0; round < ROUNDS; round++) {
            String scooter = data.addScooter(store, ScooterState.AVAILABLE);

            List<Integer> answers =
                    race(round % 2 == 0, () -> send(operator, scooter), () -> send(technician, scooter));

            assertThat(answers).as("round %d", round).containsExactlyInAnyOrder(201, 409);
            assertThat(countTickets(scooter)).isEqualTo(1);
        }
    }

    private record StoredTicket(
            String reason, String description, String status, Instant openedAt, Instant dueAt, Long bookingId) {}
}
