package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The data of the k6 load test (HE-475, HE-863): load-tests/sql/reset.sql and clean.sql, each after
 * check.sql, which load-tests/prepare.sh runs on the staging database after every staging deployment. They may only
 * touch the store "Load test", its 50 scooters (LT-01 to LT-50) and its 50 couriers
 * (load.courier01 to 50), and must stop without changing anything when one of those names belongs to
 * someone else. The scripts run in a new schema of the test PostgreSQL, with every migration.
 */
@IntegrationTest
class LoadTestDataIT {

    private static final Path SQL = Path.of("..", "load-tests", "sql");

    @Autowired
    private DataSource applicationDataSource;

    private String schema;
    private DriverManagerDataSource dataSource;
    private JdbcClient jdbc;

    @BeforeEach
    void newSchemaWithEveryMigration() {
        HikariDataSource pool = (HikariDataSource) applicationDataSource;
        schema = "load_test_" + UUID.randomUUID().toString().replace("-", "");
        dataSource = new DriverManagerDataSource(pool.getJdbcUrl(), pool.getUsername(), pool.getPassword());
        dataSource.setSchema(schema);
        jdbc = JdbcClient.create(dataSource);
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .locations("classpath:db/migration")
                .outOfOrder(true)
                .load()
                .migrate();
    }

    @AfterEach
    void dropSchema() {
        jdbc.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
    }

    /** The script after check.sql, in one transaction, as prepare.sh runs it. */
    private void run(String script) throws IOException {
        String sql = Files.readString(SQL.resolve("check.sql")) + Files.readString(SQL.resolve(script));
        new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                .executeWithoutResult(status -> new JdbcTemplate(dataSource).execute(sql));
    }

    private long store(String name) {
        return jdbc.sql("INSERT INTO stores (name, fleet_capacity) VALUES (:name, 60) RETURNING id")
                .param("name", name)
                .query(Long.class)
                .single();
    }

    private void scooter(String code, String state, long store) {
        jdbc.sql("INSERT INTO scooters (code, type, state, store_id) VALUES (:code, 'STANDARD', :state, :store)")
                .param("code", code)
                .param("state", state)
                .param("store", store)
                .update();
    }

    private long courier(String email, long store) {
        return jdbc.sql("INSERT INTO user_accounts (email, name, role, store_id)"
                        + " VALUES (:email, 'Courier', 'COURIER', :store) RETURNING id")
                .param("email", email)
                .param("store", store)
                .query(Long.class)
                .single();
    }

    private void order(String externalId, long store) {
        jdbc.sql("INSERT INTO delivery_orders (external_id, store_id, delivery_address, latitude, longitude,"
                        + " distance_km, created_at) VALUES (:id, :store, 'Rua B', 40.65, -8.65, 1.5, now())")
                .param("id", externalId)
                .param("store", store)
                .update();
    }

    /** A use in progress of the courier on the scooter, in a shift of now. */
    private void useInProgress(long courier, String scooter) {
        long shift = jdbc.sql("INSERT INTO shifts (courier_id, starts_at, ends_at)"
                        + " VALUES (:courier, now() - interval '1 hour', now() + interval '1 hour') RETURNING id")
                .param("courier", courier)
                .query(Long.class)
                .single();
        jdbc.sql("UPDATE scooters SET state = 'IN_USE' WHERE code = :scooter")
                .param("scooter", scooter)
                .update();
        jdbc.sql("INSERT INTO bookings (courier_id, scooter_code, status, delivery_address, delivery_distance_km,"
                        + " shift_id, started_at) VALUES (:courier, :scooter, 'IN_USE', 'Rua A', 1.5, :shift, now())")
                .param("courier", courier)
                .param("scooter", scooter)
                .param("shift", shift)
                .update();
    }

    private String state(String scooter) {
        return jdbc.sql("SELECT state FROM scooters WHERE code = :code")
                .param("code", scooter)
                .query(String.class)
                .single();
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }

    @Test
    @DisplayName("reset.sql creates the store, its 50 available scooters, its 50 couriers on shift and 50 open orders")
    void whenThereIsNoLoadTestData_thenResetCreatesIt() throws IOException {
        run("reset.sql");

        assertThat(count("SELECT count(*) FROM stores WHERE name = 'Load test'"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM scooters s JOIN stores t ON t.id = s.store_id"
                        + " WHERE t.name = 'Load test' AND s.state = 'AVAILABLE'"))
                .isEqualTo(50);
        assertThat(count("SELECT count(*) FROM shifts h JOIN user_accounts a ON a.id = h.courier_id"
                        + " WHERE a.email LIKE 'load.courier%' AND h.starts_at < now() AND h.ends_at > now()"))
                .isEqualTo(50);
        assertThat(count("SELECT count(*) FROM delivery_orders o JOIN stores t ON t.id = o.store_id"
                        + " WHERE t.name = 'Load test' AND o.booking_id IS NULL AND o.distance_km = 1.50"))
                .isEqualTo(50);
    }

    @Test
    @DisplayName("reset.sql undoes the previous run: its uses go and its scooters are available again")
    void whenALoadTestRanBefore_thenResetMakesItsScootersAvailableAgain() throws IOException {
        run("reset.sql");
        long courier = count("SELECT id FROM user_accounts WHERE email = 'load.courier01@demo.hipereats.test'");
        useInProgress(courier, "LT-01");

        run("reset.sql");

        assertThat(state("LT-01")).isEqualTo("AVAILABLE");
        assertThat(count("SELECT count(*) FROM bookings WHERE scooter_code = 'LT-01'"))
                .isZero();
        assertThat(count("SELECT count(*) FROM delivery_orders WHERE external_id LIKE 'load-test-%'"))
                .isEqualTo(50);
    }

    @Test
    @DisplayName("history.sql adds 6000 ended uses of the last 30 days, and the next reset.sql deletes them (HE-862)")
    void whenTheHistoryIsAdded_thenItHas30DaysOfEndedUsesUntilTheNextReset() throws IOException {
        run("reset.sql");

        run("history.sql");

        assertThat(count("SELECT count(*) FROM bookings WHERE status = 'ENDED' AND ended_at < now()"
                        + " AND started_at > now() - interval '31 days'"))
                .isEqualTo(6000);
        run("reset.sql");
        assertThat(count("SELECT count(*) FROM bookings")).isZero();
    }

    @Test
    @DisplayName("reset.sql and clean.sql leave the scooters, couriers and uses of the other stores alone")
    void whenAnotherStoreHasSimilarNames_thenResetAndCleanLeaveItsRecordsAlone() throws IOException {
        long other = store("Aveiro");
        scooter("LT-99", "RETIRED", other);
        scooter("LT-1A", "MAINTENANCE", other);
        scooter("AV-01", "AVAILABLE", other);
        long lookalike = courier("load.courier99@demo.hipereats.test", other);
        long otherCourier = courier("load.courierab@demo.hipereats.test", other);
        useInProgress(lookalike, "AV-01");
        order("load-test-99", other);
        order("load-test-1a", other);

        run("reset.sql");
        run("clean.sql");

        assertThat(state("LT-99")).isEqualTo("RETIRED");
        assertThat(state("LT-1A")).isEqualTo("MAINTENANCE");
        assertThat(state("AV-01")).isEqualTo("IN_USE");
        assertThat(count("SELECT count(*) FROM user_accounts WHERE id IN (" + lookalike + ", " + otherCourier + ")"))
                .isEqualTo(2);
        assertThat(count("SELECT count(*) FROM bookings WHERE courier_id = " + lookalike))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM stores WHERE name = 'Load test'"))
                .isZero();
        assertThat(count("SELECT count(*) FROM scooters WHERE code ~ '^LT-[0-9]{2}$'"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM delivery_orders WHERE store_id = " + other))
                .isEqualTo(2);
        assertThat(count("SELECT count(*) FROM delivery_orders")).isEqualTo(2);
    }

    @Test
    @DisplayName("reset.sql stops without a change when a scooter LT-01 to LT-50 belongs to another store")
    void whenAnotherStoreHasALoadTestScooterCode_thenResetStopsWithoutAChange() {
        long other = store("Aveiro");
        scooter("LT-07", "RETIRED", other);

        assertThatThrownBy(() -> run("reset.sql"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("LT-07");

        assertThat(state("LT-07")).isEqualTo("RETIRED");
        assertThat(count("SELECT count(*) FROM stores")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM user_accounts")).isZero();
    }

    @Test
    @DisplayName("reset.sql and clean.sql stop without a change when a load test courier belongs to another store")
    void whenALoadTestCourierBelongsToAnotherStore_thenResetAndCleanStopWithoutAChange() {
        long other = store("Aveiro");
        long courier = courier("load.courier07@demo.hipereats.test", other);

        assertThatThrownBy(() -> run("reset.sql"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("load.courier07");
        assertThatThrownBy(() -> run("clean.sql"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("load.courier07");

        assertThat(count("SELECT count(*) FROM user_accounts WHERE id = " + courier))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM stores")).isEqualTo(1);
    }

    @Test
    @DisplayName("reset.sql stops without a change when a store of the chain is also called Load test")
    void whenARealStoreIsCalledLoadTest_thenResetStopsWithoutAChange() {
        long real = store("Load test");
        scooter("AV-01", "AVAILABLE", real);

        assertThatThrownBy(() -> run("reset.sql"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Load test");

        assertThat(count("SELECT count(*) FROM scooters")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM user_accounts")).isZero();
    }

    @Test
    @DisplayName("reset.sql stops without a change when an order load-test-1 to 50 belongs to another store")
    void whenAnotherStoreHasALoadTestOrder_thenResetStopsWithoutAChange() {
        long other = store("Aveiro");
        order("load-test-7", other);

        assertThatThrownBy(() -> run("reset.sql"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("load-test-7");

        assertThat(count("SELECT count(*) FROM delivery_orders WHERE store_id = " + other))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM stores")).isEqualTo(1);
    }
}
