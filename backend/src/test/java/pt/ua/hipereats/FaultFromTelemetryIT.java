package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.in.ChangeScooterStateUseCase;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.application.port.in.ReportFaultUseCase;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * A scooter reports a fault (HE-197), on the whole application and a real PostgreSQL: what is stored,
 * and what happens when a courier books the scooter at the same moment.
 */
@IntegrationTest
class FaultFromTelemetryIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String BRAKE = "BRAKE_FAULT";
    private static final int ROUNDS = 10;
    /** The head start of one of the two, which alternates between the rounds. */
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
    private ReportFaultUseCase reportFault;

    @Autowired
    private ChangeScooterStateUseCase fleet;

    private FleetTestData data;
    private JdbcClient jdbc;
    private long store;
    private UserAccount courier;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        store = data.createStore(50);
        clock.setTimeOfToday(LocalTime.of(18, 50));
        courier = accounts.create("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER, store);
        data.addShift(courier.id(), at(LocalTime.of(6, 0)), at(LocalTime.of(23, 0)));
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    private Instant at(LocalTime time) {
        return clock.today().atTime(time).atZone(LISBON).toInstant();
    }

    private void record(String scooter, int secondsFromNow, String fault) {
        telemetry.record(new TelemetryReading(
                scooter,
                clock.instant().plusSeconds(secondsFromNow).atOffset(ZoneOffset.UTC),
                80,
                40.64,
                -8.65,
                true,
                fault));
    }

    private int startUse(String token, String scooter) {
        return client.post()
                .uri("/api/v1/bookings")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "scooterCode",
                        scooter,
                        "orderId",
                        data.addOrderFor(scooter, null, BigDecimal.ONE, clock.instant())))
                .exchange()
                .returnResult(String.class)
                .getStatus()
                .value();
    }

    private int countTickets(String scooter) {
        return jdbc.sql("SELECT count(*) FROM maintenance_tickets WHERE scooter_code = :code")
                .param("code", scooter)
                .query(Integer.class)
                .single();
    }

    private String faultOfTheUseOf(String scooter) {
        return (String) jdbc.sql("SELECT fault_code FROM bookings WHERE scooter_code = :code")
                .param("code", scooter)
                .query()
                .singleRow()
                .get("fault_code");
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: the fault of a use is stored in the database, so a restart of the backend does not lose it")
    void whenAScooterInUseReportsAFault_thenTheFaultIsStoredOnItsBooking() {
        String scooter = data.addScooter(store, ScooterState.AVAILABLE);
        record(scooter, 0, null);
        assertThat(startUse(accounts.tokenOf(courier), scooter)).isEqualTo(201);

        record(scooter, 5, BRAKE);

        assertThat(faultOfTheUseOf(scooter)).isEqualTo(BRAKE);
        assertThat(data.stateOf(scooter)).isEqualTo(ScooterState.IN_USE);
        assertThat(countTickets(scooter)).isZero();
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a faulty scooter activated again goes back to maintenance with the ticket it has")
    void whenAFaultyScooterIsActivatedAgain_thenItGoesBackToMaintenanceWithTheSameTicket() {
        String scooter = data.addScooter(store, ScooterState.AVAILABLE);
        record(scooter, 0, BRAKE);
        fleet.deactivate(scooter);
        fleet.activate(scooter);

        record(scooter, 5, BRAKE);

        assertThat(data.stateOf(scooter)).isEqualTo(ScooterState.MAINTENANCE);
        assertThat(countTickets(scooter)).isEqualTo(1);
    }

    @Test
    @Requirement("HE-197")
    void whenTheTicketOfAFaultCannotBeStored_thenTheScooterStaysAvailable() {
        String scooter = data.addScooter(store, ScooterState.AVAILABLE);
        String constraint = "no_ticket_of_" + scooter.replace("-", "_").toLowerCase(Locale.ROOT);
        jdbc.sql("ALTER TABLE maintenance_tickets ADD CONSTRAINT " + constraint + " CHECK (scooter_code <> '" + scooter
                        + "')")
                .update();
        try {
            Instant now = clock.instant();
            assertThatThrownBy(() -> reportFault.report(scooter, BRAKE, now))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining(constraint);
            assertThat(data.stateOf(scooter)).isEqualTo(ScooterState.AVAILABLE);
        } finally {
            jdbc.sql("ALTER TABLE maintenance_tickets DROP CONSTRAINT " + constraint)
                    .update();
        }
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a fault reported while a courier starts a use is never lost: a ticket, or the fault on the use")
    void whenAFaultIsReportedWhileACourierStartsAUse_thenTheScooterIsInMaintenanceOrTheUseKeepsTheFault()
            throws Exception {
        String token = accounts.tokenOf(courier);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                String scooter = data.addScooter(store, ScooterState.AVAILABLE);
                record(scooter, 0, null);
                boolean faultAhead = round % 2 == 0;
                CountDownLatch go = new CountDownLatch(1);
                Future<?> fault = pool.submit(() -> {
                    go.await();
                    Thread.sleep(faultAhead ? 0 : HEAD_START_MS);
                    record(scooter, 5, BRAKE);
                    return null;
                });
                Future<Integer> start = pool.submit(() -> {
                    go.await();
                    Thread.sleep(faultAhead ? HEAD_START_MS : 0);
                    return startUse(token, scooter);
                });
                go.countDown();
                fault.get();
                int status = start.get();

                if (status == 201) {
                    assertThat(data.stateOf(scooter)).as("round %d", round).isEqualTo(ScooterState.IN_USE);
                    assertThat(faultOfTheUseOf(scooter)).as("round %d", round).isEqualTo(BRAKE);
                    assertThat(countTickets(scooter)).as("round %d", round).isZero();
                } else {
                    assertThat(status).as("round %d", round).isEqualTo(409);
                    assertThat(data.stateOf(scooter)).as("round %d", round).isEqualTo(ScooterState.MAINTENANCE);
                    assertThat(countTickets(scooter)).as("round %d", round).isEqualTo(1);
                }
                // The courier has no active booking when the next round starts (BR4).
                jdbc.sql("DELETE FROM bookings WHERE courier_id = :courier")
                        .param("courier", courier.id())
                        .update();
            }
        } finally {
            pool.shutdown();
        }
    }
}
