package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * The migration that gives every maintenance ticket its SLA deadline (HE-200, BR9), also those opened
 * before it. Flyway runs the migrations in a new schema of the same PostgreSQL, with a session time
 * zone that is neither Lisbon nor UTC, so that a migration that reads the peaks in the zone of the
 * session fails.
 */
@IntegrationTest
class MaintenanceTicketDeadlineMigrationIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    /** The migration that created the tickets, without a deadline (HE-34). */
    private static final String TICKETS_WITHOUT_DEADLINE = "202612092200";

    /** When each ticket was opened and when it is due, in Lisbon. */
    private static final Map<String, String> DEADLINES = Map.ofEntries(
            Map.entry("2026-12-09T05:29", "2026-12-09T13:29"),
            Map.entry("2026-12-09T05:31", "2026-12-09T13:30"),
            Map.entry("2026-12-09T11:29", "2026-12-09T13:30"),
            Map.entry("2026-12-09T11:30", "2026-12-09T13:30"),
            Map.entry("2026-12-09T14:29", "2026-12-09T16:29"),
            Map.entry("2026-12-09T14:30", "2026-12-09T21:00"),
            Map.entry("2026-12-09T18:59", "2026-12-09T21:00"),
            Map.entry("2026-12-09T19:00", "2026-12-09T21:00"),
            Map.entry("2026-12-09T21:59", "2026-12-09T23:59"),
            Map.entry("2026-12-09T22:00", "2026-12-10T06:00"),
            // Summer time: in UTC these are 10:30 and 13:30.
            Map.entry("2026-07-15T11:30", "2026-07-15T13:30"),
            Map.entry("2026-07-15T14:30", "2026-07-15T21:00"),
            // The clock changes that night: 8 hours elapse.
            Map.entry("2026-10-24T22:00", "2026-10-25T05:00"),
            Map.entry("2027-03-27T22:00", "2027-03-28T07:00"));

    @Autowired
    private DataSource applicationDataSource;

    private String schema;
    private DriverManagerDataSource dataSource;
    private JdbcClient jdbc;
    private FleetTestData data;

    @BeforeEach
    void newSchema() {
        HikariDataSource pool = (HikariDataSource) applicationDataSource;
        schema = "migration_" + UUID.randomUUID().toString().replace("-", "");
        dataSource = new DriverManagerDataSource(pool.getJdbcUrl(), pool.getUsername(), pool.getPassword());
        dataSource.setSchema(schema);
        jdbc = JdbcClient.create(dataSource);
        data = new FleetTestData(dataSource);
    }

    @AfterEach
    void dropSchema() {
        jdbc.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
    }

    private void migrateTo(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .locations("classpath:db/migration")
                .outOfOrder(true)
                .initSql("SET TIME ZONE 'Pacific/Kiritimati'")
                .target(version)
                .load()
                .migrate();
    }

    private static Instant lisbon(String time) {
        return LocalDateTime.parse(time).atZone(LISBON).toInstant();
    }

    /** A ticket as HE-34 stored it, without a deadline, for a scooter of its own. */
    private void insertTicketWithoutDeadline(Instant openedAt) {
        String scooter = data.addScooter(data.createStore(1), ScooterState.MAINTENANCE);
        jdbc.sql("INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at)"
                        + " VALUES (:scooter, 'LOW_BATTERY', 'OPEN', :opened)")
                .param("scooter", scooter)
                .param("opened", Timestamp.from(openedAt))
                .update();
    }

    private Map<Instant, Instant> storedDeadlines() {
        Map<Instant, Instant> deadlines = new HashMap<>();
        jdbc.sql("SELECT opened_at, due_at FROM maintenance_tickets").query(row -> {
            deadlines.put(
                    row.getTimestamp("opened_at").toInstant(),
                    row.getTimestamp("due_at").toInstant());
        });
        return deadlines;
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the tickets opened before the migration get the deadline of when they were opened")
    void whenThereAreTicketsWithoutADeadline_thenTheMigrationGivesThemTheirs() {
        migrateTo(TICKETS_WITHOUT_DEADLINE);
        Map<Instant, Instant> expected = new HashMap<>();
        DEADLINES.forEach((openedAt, dueAt) -> {
            insertTicketWithoutDeadline(lisbon(openedAt));
            expected.put(lisbon(openedAt), lisbon(dueAt));
        });

        migrateTo("latest");

        assertThat(storedDeadlines()).containsExactlyInAnyOrderEntriesOf(expected);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the database refuses a ticket without a deadline")
    void whenATicketHasNoDeadline_thenTheDatabaseRefusesIt() {
        migrateTo("latest");

        assertThatThrownBy(() -> insertTicketWithoutDeadline(lisbon("2026-12-09T11:30")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("due_at");
    }
}
