package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.zaxxer.hikari.HikariDataSource;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * The demo data of the fleet and the accounts (HE-477): {@code db/demo/afterMigrate__demo_fleet_and_accounts.sql},
 * a Flyway callback that runs after every migration where Docker Compose adds {@code db/demo} to
 * Flyway's locations (also on the deployment server). The stores and scooters are those of the
 * fleet simulator ({@code simulator/src/main/resources/application.yml}), so their telemetry
 * reaches scooters the platform knows.
 *
 * <p>Here Flyway itself runs it on the real PostgreSQL, as at start-up, on a connection of its own,
 * with its own history table (as in DemoShiftsIT).
 */
@IntegrationTest
class DemoFleetIT {

    private static final List<String> STORES = List.of("Aveiro", "Ílhavo", "Águeda");
    private static final Map<String, String> CODES = Map.of("Aveiro", "AV", "Ílhavo", "IL", "Águeda", "AG");

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcClient jdbc;

    @Value("${spring.flyway.placeholders.demoFirstDay}")
    private String demoFirstDay;

    /** What Flyway does at every start where the demo data is on: migrate with db/demo. */
    private void startWithTheDemoData() {
        HikariDataSource pool = (HikariDataSource) dataSource;
        DriverManagerDataSource ownConnection =
                new DriverManagerDataSource(pool.getJdbcUrl(), pool.getUsername(), pool.getPassword());
        Flyway.configure()
                .dataSource(ownConnection)
                .locations("classpath:db/demo")
                .table("demo_fleet_test_history")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .placeholders(Map.of("demoFirstDay", demoFirstDay))
                .load()
                .migrate();
    }

    /**
     * The codes of the scooters at the store of this scooter. Other tests also create stores named
     * Aveiro in the shared database, so the store is found by its scooter, not by its name.
     */
    private List<String> codesAtTheStoreOf(String code) {
        return jdbc.sql("SELECT code FROM scooters"
                        + " WHERE store_id = (SELECT store_id FROM scooters WHERE code = :code) ORDER BY code")
                .param("code", code)
                .query(String.class)
                .list();
    }

    private String storeNameOf(String code) {
        return jdbc.sql("SELECT stores.name FROM stores JOIN scooters ON scooters.store_id = stores.id"
                        + " WHERE scooters.code = :code")
                .param("code", code)
                .query(String.class)
                .single();
    }

    private String column(String column, String code) {
        return jdbc.sql("SELECT " + column + " FROM scooters WHERE code = :code")
                .param("code", code)
                .query(String.class)
                .single();
    }

    private int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }

    /**
     * Every test starts as a server that never had the demo data: the demo scooters and accounts (with
     * their shifts) that an earlier test loaded in the shared database are erased. Their stores stay
     * (with whatever name a test gave them): the script must not depend on them.
     */
    @BeforeEach
    void withoutTheDemoData() {
        jdbc.sql("DELETE FROM user_accounts WHERE email LIKE '%@demo.hipereats.test'")
                .update();
        jdbc.sql("DELETE FROM scooters WHERE code ~ '^(AV|IL|AG)-[0-9]{2}$'").update();
    }

    private Integer capacityOfTheStoreOf(String code) {
        return jdbc.sql("SELECT stores.fleet_capacity FROM stores JOIN scooters ON scooters.store_id = stores.id"
                        + " WHERE scooters.code = :code")
                .param("code", code)
                .query(Integer.class)
                .single();
    }

    @Test
    @Requirement("HE-477")
    void whenTheDemoDataIsLoaded_thenEveryStoreOfTheSimulatorHasItsTenScooters() {
        startWithTheDemoData();

        for (String store : STORES) {
            String prefix = CODES.get(store);
            List<String> expected = IntStream.rangeClosed(1, 10)
                    .mapToObj(n -> "%s-%02d".formatted(prefix, n))
                    .toList();
            assertThat(storeNameOf(prefix + "-01")).isEqualTo(store);
            assertThat(codesAtTheStoreOf(prefix + "-01")).as(store).isEqualTo(expected);
            // As in the simulator: 7 standard, then 3 long range.
            assertThat(column("type", prefix + "-07")).isEqualTo("STANDARD");
            assertThat(column("type", prefix + "-08")).isEqualTo("LONG_RANGE");
            assertThat(column("type", prefix + "-10")).isEqualTo("LONG_RANGE");
        }
    }

    /** Reserved and in use need a booking, which the demo data does not have yet. */
    @Test
    @Requirement("HE-477")
    void whenTheDemoDataIsLoaded_thenTheFleetShowsTheStatesTheOperatorWorksWith() {
        startWithTheDemoData();

        assertThat(jdbc.sql("SELECT DISTINCT state FROM scooters WHERE code ~ '^(AV|IL|AG)-[0-9]{2}$'")
                        .query(String.class)
                        .list())
                .containsExactlyInAnyOrder("AVAILABLE", "MAINTENANCE", "INACTIVE", "RETIRED");
    }

    /** The states docs/demo-data.md promises, scooter by scooter. */
    @Test
    @Requirement("HE-477")
    void whenTheDemoDataIsLoadedOnAServerWithoutIt_thenEachScooterHasTheStateTheDocsGive() {
        startWithTheDemoData();

        for (String prefix : List.of("AV", "IL", "AG")) {
            assertThat(column("state", prefix + "-01")).as(prefix + "-01").isEqualTo("AVAILABLE");
            assertThat(column("state", prefix + "-07")).as(prefix + "-07").isEqualTo("MAINTENANCE");
            assertThat(column("state", prefix + "-09")).as(prefix + "-09").isEqualTo("AVAILABLE");
        }
        assertThat(column("state", "AV-10")).isEqualTo("INACTIVE");
        assertThat(column("state", "IL-10")).isEqualTo("INACTIVE");
        assertThat(column("state", "AG-10")).isEqualTo("RETIRED");
    }

    /**
     * BR13: a store that already exists with the same name, with its own capacity and scooters, is not
     * the demo store. The demo scooters go to a store of their own, with room for them.
     */
    @Test
    @Requirement("HE-477")
    void whenAStoreWithTheNameOfADemoStoreAlreadyExists_thenTheDemoScootersGoToAStoreOfTheirOwn() {
        // Only this one is named Aveiro (the stores of other tests are renamed), with 5 places.
        jdbc.sql("UPDATE stores SET name = name || ' (other test)' WHERE name = 'Aveiro'")
                .update();
        long existing = jdbc.sql("INSERT INTO stores (name, fleet_capacity) VALUES ('Aveiro', 5) RETURNING id")
                .query(Long.class)
                .single();

        startWithTheDemoData();

        assertThat(count("SELECT count(*) FROM scooters WHERE store_id = " + existing))
                .isZero();
        assertThat(codesAtTheStoreOf("AV-01")).hasSize(10);
        assertThat(capacityOfTheStoreOf("AV-01")).isEqualTo(12);
        assertThat(storeNameOf("AV-01")).isEqualTo("Aveiro");
    }

    /** A demo store is found by its scooters, not by its name, so renaming it creates no copy. */
    @Test
    @Requirement("HE-477")
    void whenADemoStoreIsRenamed_thenTheNextStartCreatesNoEmptyCopyOfIt() {
        startWithTheDemoData();
        jdbc.sql("UPDATE stores SET name = 'Aveiro Centro'"
                        + " WHERE id = (SELECT store_id FROM scooters WHERE code = 'AV-01')")
                .update();
        int storesBefore = count("SELECT count(*) FROM stores");
        jdbc.sql("DELETE FROM user_accounts WHERE email = 'courier2.aveiro@demo.hipereats.test'")
                .update();

        startWithTheDemoData();

        assertThat(count("SELECT count(*) FROM stores")).isEqualTo(storesBefore);
        assertThat(storeNameOf("AV-01")).isEqualTo("Aveiro Centro");
        // An account that was missing goes back to the renamed store.
        assertThat(count("SELECT count(*) FROM user_accounts WHERE email = 'courier2.aveiro@demo.hipereats.test'"
                        + " AND store_id = (SELECT store_id FROM scooters WHERE code = 'AV-01')"))
                .isEqualTo(1);
    }

    @Test
    @Requirement("HE-477")
    void whenTheDemoDataIsLoaded_thenThereAreDemoAccountsOfEveryRoleExceptAdmin() {
        startWithTheDemoData();

        assertThat(jdbc.sql("SELECT role, count(*) FROM user_accounts"
                                + " WHERE email LIKE '%@demo.hipereats.test' GROUP BY role")
                        .query((row, n) -> Map.entry(row.getString(1), row.getInt(2)))
                        .list())
                .containsExactlyInAnyOrder(
                        Map.entry("OPERATOR", 1),
                        Map.entry("CHAIN_MANAGER", 1),
                        Map.entry("COURIER", 6),
                        Map.entry("TECHNICIAN", 3));
    }

    @Test
    @Requirement("HE-477")
    void whenTheDemoDataIsLoaded_thenEveryDemoCourierAndTechnicianWorksAtItsStore() {
        startWithTheDemoData();

        assertThat(jdbc.sql("SELECT user_accounts.email FROM user_accounts"
                                + " WHERE user_accounts.email LIKE '%@demo.hipereats.test'"
                                + " AND store_id = (SELECT store_id FROM scooters WHERE code = 'AV-01')"
                                + " ORDER BY user_accounts.email")
                        .query(String.class)
                        .list())
                .containsExactly(
                        "courier1.aveiro@demo.hipereats.test",
                        "courier2.aveiro@demo.hipereats.test",
                        "technician.aveiro@demo.hipereats.test");
        assertThat(count("SELECT count(*) FROM user_accounts WHERE email LIKE '%@demo.hipereats.test'"
                        + " AND role IN ('COURIER', 'TECHNICIAN') AND store_id IS NULL"))
                .isZero();
    }

    /** The fleet and the accounts are loaded before the demo shifts, which then cover the demo couriers. */
    @Test
    @Requirement("HE-477")
    void whenTheDemoDataIsLoaded_thenTheDemoCouriersHaveTheirShifts() {
        startWithTheDemoData();

        // Only the 60 days from the first day: another test (DemoShiftsIT) may have loaded the demo data
        // with another first day in the shared database.
        assertThat(jdbc.sql("SELECT count(*) FROM shifts JOIN user_accounts ON user_accounts.id = shifts.courier_id"
                                + " WHERE user_accounts.email = 'courier1.aveiro@demo.hipereats.test'"
                                + " AND shifts.starts_at >= (" + demoFirstDay
                                + ")::timestamp AT TIME ZONE 'Europe/Lisbon'"
                                + " AND shifts.starts_at < (" + demoFirstDay + " + 60)::timestamp"
                                + " AT TIME ZONE 'Europe/Lisbon'")
                        .query(Integer.class)
                        .single())
                .isEqualTo(120);
    }

    /** The script runs at every start: it adds what is missing and keeps what the users changed. */
    @Test
    @Requirement("HE-477")
    void whenTheApplicationStartsAgain_thenNothingIsDuplicatedAndTheChangesAreKept() {
        startWithTheDemoData();
        int storesNamedAveiro = count("SELECT count(*) FROM stores WHERE name = 'Aveiro'");
        jdbc.sql("UPDATE scooters SET state = 'MAINTENANCE' WHERE code = 'AV-01'")
                .update();
        jdbc.sql("UPDATE user_accounts SET active = false WHERE email = 'courier2.aveiro@demo.hipereats.test'")
                .update();

        startWithTheDemoData();

        assertThat(count("SELECT count(*) FROM stores WHERE name = 'Aveiro'")).isEqualTo(storesNamedAveiro);
        assertThat(codesAtTheStoreOf("AV-01")).hasSize(10);
        assertThat(column("state", "AV-01")).isEqualTo("MAINTENANCE");
        assertThat(count("SELECT count(*) FROM user_accounts WHERE email LIKE '%@demo.hipereats.test'"))
                .isEqualTo(11);
        assertThat(count("SELECT count(*) FROM user_accounts"
                        + " WHERE email = 'courier2.aveiro@demo.hipereats.test' AND NOT active"))
                .isEqualTo(1);
    }
}
