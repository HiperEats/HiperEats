package pt.ua.hipereats.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.port.out.UsageReportRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.report.TicketTimes;
import pt.ua.hipereats.domain.report.UseTime;

/**
 * What the business KPIs are computed from, read on the real PostgreSQL (HE-484): the edges of the span of each
 * query. The span of these tests is 2 and 3 November 2026 (UTC); each test has a store of its own, so the rows of
 * other tests are in other entries of the maps.
 */
@IntegrationTest
class JdbcUsageReportRepositoryIT {

    private static final Instant FROM = Instant.parse("2026-11-02T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-11-04T00:00:00Z");

    @Autowired
    private UsageReportRepository reports;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private JdbcClient jdbc;

    private FleetTestData data;
    private long store;
    private long courier;
    private long shift;

    @BeforeEach
    void aStoreAndACourier(@Autowired DataSource dataSource) {
        data = new FleetTestData(dataSource);
        store = data.createStore(10);
        courier = accounts.save(UserAccount.newAccount("kpi-" + UUID.randomUUID() + "@example.test", Role.COURIER))
                .id();
        data.addShift(courier, Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-12-01T00:00:00Z"));
        shift = jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier")
                .param("courier", courier)
                .query(Long.class)
                .single();
    }

    private void endedUse(String scooter, String startedAt, String endedAt) {
        jdbc.sql(
                        "INSERT INTO bookings (courier_id, scooter_code, status, delivery_address, delivery_distance_km,"
                                + " shift_id, started_at, ended_at, overtime_charge)"
                                + " VALUES (:courier, :code, 'ENDED', 'Rua Direita 10, Aveiro', 1, :shift, :started, :ended, 0)")
                .param("courier", courier)
                .param("code", scooter)
                .param("shift", shift)
                .param("started", Timestamp.from(Instant.parse(startedAt)))
                .param("ended", Timestamp.from(Instant.parse(endedAt)))
                .update();
    }

    private void useInProgress(String scooter, String startedAt) {
        jdbc.sql("INSERT INTO bookings (courier_id, scooter_code, status, delivery_address, delivery_distance_km,"
                        + " shift_id, started_at) VALUES (:courier, :code, 'IN_USE', 'Rua Direita 10, Aveiro', 1,"
                        + " :shift, :started)")
                .param("courier", courier)
                .param("code", scooter)
                .param("shift", shift)
                .param("started", Timestamp.from(Instant.parse(startedAt)))
                .update();
    }

    private void ticket(String openedAt, String dueAt, String resolvedAt) {
        jdbc.sql("INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at, due_at, resolved_at)"
                        + " VALUES (:code, 'LOW_BATTERY', :status, :opened, :due, :resolved)")
                .param("code", data.addScooter(store, ScooterState.MAINTENANCE))
                .param("status", resolvedAt == null ? "OPEN" : "RESOLVED")
                .param("opened", Timestamp.from(Instant.parse(openedAt)))
                .param("due", Timestamp.from(Instant.parse(dueAt)))
                .param("resolved", resolvedAt == null ? null : Timestamp.from(Instant.parse(resolvedAt)))
                .update();
    }

    @Test
    @Requirement("HE-484")
    void whenAScooterIsNotRetired_thenItCountsInTheFleetWhateverItsState() {
        data.addScooter(store, ScooterState.INACTIVE);
        data.addScooter(store, ScooterState.AVAILABLE);
        data.addScooter(store, ScooterState.MAINTENANCE);
        data.addScooter(store, ScooterState.RETIRED);

        assertThat(reports.fleetSizeByStore(FROM, TO)).containsEntry(store, 3);
    }

    @Test
    @Requirement("HE-484")
    void whenARetiredScooterWasInUseInTheSpan_thenItCountsInTheFleet() {
        String usedInTheSpan = data.addScooter(store, ScooterState.RETIRED);
        String usedJustBefore = data.addScooter(store, ScooterState.RETIRED);
        endedUse(usedInTheSpan, "2026-11-01T23:00:00Z", "2026-11-02T00:00:01Z");
        endedUse(usedJustBefore, "2026-11-01T22:00:00Z", "2026-11-02T00:00:00Z");

        assertThat(reports.fleetSizeByStore(FROM, TO)).containsEntry(store, 1);
    }

    @Test
    @Requirement("HE-484")
    void whenAUseOverlapsTheSpan_thenItIsReadForItsStore() {
        String scooter = data.addScooter(store, ScooterState.IN_USE);
        endedUse(scooter, "2026-11-01T23:30:00Z", "2026-11-02T00:30:00Z");
        endedUse(scooter, "2026-11-03T23:30:00Z", "2026-11-04T00:30:00Z");
        useInProgress(scooter, "2026-11-03T23:59:59Z");

        assertThat(reports.usesByStore(FROM, TO).get(store))
                .containsExactlyInAnyOrder(
                        new UseTime(Instant.parse("2026-11-01T23:30:00Z"), Instant.parse("2026-11-02T00:30:00Z")),
                        new UseTime(Instant.parse("2026-11-03T23:30:00Z"), Instant.parse("2026-11-04T00:30:00Z")),
                        new UseTime(Instant.parse("2026-11-03T23:59:59Z"), null));
    }

    @Test
    @Requirement("HE-484")
    void whenAUseEndsAtTheStartOrStartsAtTheEndOfTheSpan_thenItIsNotRead() {
        String scooter = data.addScooter(store, ScooterState.AVAILABLE);
        endedUse(scooter, "2026-11-01T23:00:00Z", "2026-11-02T00:00:00Z");
        endedUse(scooter, "2026-11-04T00:00:00Z", "2026-11-04T01:00:00Z");

        assertThat(reports.usesByStore(FROM, TO)).doesNotContainKey(store);
    }

    @Test
    @Requirement("HE-484")
    void whenATicketIsDueOrClosedInTheSpan_thenItIsReadForItsStore() {
        ticket("2026-11-03T22:00:00Z", "2026-11-03T23:59:59Z", null);
        ticket("2026-11-01T10:00:00Z", "2026-11-01T12:00:00Z", "2026-11-02T00:00:00Z");

        assertThat(reports.ticketsByStore(FROM, TO).get(store))
                .containsExactlyInAnyOrder(
                        new TicketTimes(
                                Instant.parse("2026-11-03T22:00:00Z"), Instant.parse("2026-11-03T23:59:59Z"), null),
                        new TicketTimes(
                                Instant.parse("2026-11-01T10:00:00Z"),
                                Instant.parse("2026-11-01T12:00:00Z"),
                                Instant.parse("2026-11-02T00:00:00Z")));
    }

    @Test
    @Requirement("HE-484")
    void whenATicketIsNeitherDueNorClosedInTheSpan_thenItIsNotRead() {
        ticket("2026-11-03T22:00:00Z", "2026-11-04T00:00:00Z", "2026-11-04T00:30:00Z");
        ticket("2026-11-01T10:00:00Z", "2026-11-01T12:00:00Z", "2026-11-01T23:59:59Z");
        ticket("2026-11-01T10:00:00Z", "2026-11-01T12:00:00Z", null);

        assertThat(reports.ticketsByStore(FROM, TO)).doesNotContainKey(store);
    }

    @Test
    @Requirement("HE-484")
    void whenAStoreHasNoScooters_thenItIsNotInTheFleets() {
        assertThat(reports.fleetSizeByStore(FROM, TO)).doesNotContainKey(store);
    }
}
