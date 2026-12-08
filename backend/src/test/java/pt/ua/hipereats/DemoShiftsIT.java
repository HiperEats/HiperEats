package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * The demo data of the shifts (HE-214): {@code db/demo/afterMigrate__demo_shifts.sql}, a Flyway
 * callback that runs after every migration where Docker Compose adds {@code db/demo} to Flyway's
 * locations, so the 60 days move forward with the date. Its first day is the placeholder
 * {@code demoFirstDay}, set in {@code application.properties}.
 *
 * <p>Here Flyway itself runs it on the real PostgreSQL, as at start-up, on a connection of its own
 * (never one of the application's pool), with its own history table, and with a session time zone
 * that is neither Lisbon nor UTC, so that a script that reads dates or times in the session's zone
 * instead of Europe/Lisbon fails.
 */
@IntegrationTest
class DemoShiftsIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    /** Fourteen hours ahead of UTC, and eleven behind: one of them is on another date than Lisbon at any hour. */
    private static final List<String> FAR_ZONES = List.of("Pacific/Kiritimati", "Pacific/Pago_Pago");

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcClient jdbc;

    /** The first day of the demo shifts, as the application configures it. */
    @Value("${spring.flyway.placeholders.demoFirstDay}")
    private String demoFirstDay;

    private FleetTestData data;

    @BeforeEach
    void testData() {
        data = new FleetTestData(dataSource);
    }

    private long account(Role role) {
        return accounts.save(UserAccount.newAccount(
                        role.name().toLowerCase() + "-" + UUID.randomUUID() + "@example.test", role))
                .id();
    }

    /** What Flyway does at every start where the demo data is on: migrate with db/demo. */
    private void startWithTheDemoData(String sessionZone, String firstDay) {
        HikariDataSource pool = (HikariDataSource) dataSource;
        DriverManagerDataSource ownConnection =
                new DriverManagerDataSource(pool.getJdbcUrl(), pool.getUsername(), pool.getPassword());
        Flyway.configure()
                .dataSource(ownConnection)
                .locations("classpath:db/demo")
                .table("demo_shifts_test_history")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .placeholders(Map.of("demoFirstDay", firstDay))
                .initSql("SET TIME ZONE '" + sessionZone + "'")
                .load()
                .migrate();
    }

    private void startWithTheDemoData() {
        startWithTheDemoData(FAR_ZONES.getFirst(), demoFirstDay);
    }

    private void deleteTheShiftsOf(long courier) {
        jdbc.sql("DELETE FROM shifts WHERE courier_id = :courier")
                .param("courier", courier)
                .update();
    }

    private List<Instant> startsOf(long courierId) {
        return jdbc.sql("SELECT starts_at FROM shifts WHERE courier_id = :courier ORDER BY starts_at")
                .param("courier", courierId)
                .query(Instant.class)
                .list();
    }

    private static Instant lisbon(LocalDate day, String time) {
        return day.atTime(LocalTime.parse(time)).atZone(LISBON).toInstant();
    }

    @Test
    @Requirement("HE-214")
    void whenTheDemoDataIsLoaded_thenEveryCourierHasTwoShiftsADayForTheNext60DaysFromTodayInLisbon() {
        long rita = account(Role.COURIER);
        long joana = account(Role.COURIER);

        for (String zone : FAR_ZONES) {
            deleteTheShiftsOf(rita);
            deleteTheShiftsOf(joana);
            LocalDate before = LocalDate.now(LISBON);

            startWithTheDemoData(zone, demoFirstDay);

            // The database reads the date at its own moment: around midnight it may be the next day.
            LocalDate today = LocalDate.ofInstant(startsOf(rita).getFirst(), LISBON);
            assertThat(today).as(zone).isBetween(before, LocalDate.now(LISBON));
            for (long courier : List.of(rita, joana)) {
                List<Instant> starts = startsOf(courier);
                assertThat(starts).as(zone).hasSize(120);
                assertThat(starts.getFirst()).as(zone).isEqualTo(lisbon(today, "11:00"));
                assertThat(starts.get(1)).as(zone).isEqualTo(lisbon(today, "18:00"));
                assertThat(starts.getLast()).as(zone).isEqualTo(lisbon(today.plusDays(59), "18:00"));
            }
        }
    }

    /**
     * Every shift starts at 11:00 or 18:00 in Lisbon and lasts four hours, also across the change to
     * summer time: the first day is pinned to 1 March 2027, so the 60 days cross 28 March 2027.
     */
    @Test
    @Requirement("HE-214")
    void whenTheDaysCrossTheChangeToSummerTime_thenEveryShiftIsAt11Or18InLisbonAndLastsFourHours() {
        long courier = account(Role.COURIER);

        startWithTheDemoData(FAR_ZONES.getFirst(), "date '2027-03-01'");

        List<Instant> starts = startsOf(courier);
        assertThat(starts).hasSize(120);
        assertThat(starts).contains(lisbon(LocalDate.of(2027, 3, 29), "11:00"));
        assertThat(jdbc.sql("SELECT count(*) FROM shifts WHERE courier_id = :courier"
                                + " AND ((starts_at AT TIME ZONE 'Europe/Lisbon')::time NOT IN (time '11:00', time '18:00')"
                                + " OR ends_at - starts_at <> interval '4 hours')")
                        .param("courier", courier)
                        .query(Integer.class)
                        .single())
                .isZero();
    }

    @Test
    @Requirement("HE-214")
    void whenTheDemoDataIsLoaded_thenAccountsThatAreNotCouriersHaveNoShifts() {
        long operator = account(Role.OPERATOR);
        long courier = account(Role.COURIER);

        startWithTheDemoData();

        assertThat(data.countShifts(operator)).isZero();
        assertThat(data.countShifts(courier)).isEqualTo(120);
    }

    /** The 60 days move forward with the date: the script runs again at every start. */
    @Test
    @Requirement("HE-214")
    void whenTheApplicationStartsAgain_thenTheMissingShiftsAreLoadedAgain() {
        long courier = account(Role.COURIER);
        startWithTheDemoData();
        deleteTheShiftsOf(courier);

        startWithTheDemoData();

        assertThat(data.countShifts(courier)).isEqualTo(120);
    }

    @Test
    @Requirement("HE-214")
    void whenTheApplicationStartsAgain_thenNoShiftIsDuplicated() {
        long courier = account(Role.COURIER);
        startWithTheDemoData();

        startWithTheDemoData();

        assertThat(data.countShifts(courier)).isEqualTo(120);
    }
}
