package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/** {@code POST /api/v1/stores} with the real database (HE-859): the store is stored once per name. */
@IntegrationTest
class StoreRegistrationIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    /** "Bearer ..." of an operator, the role that registers stores. */
    private String operator;

    @BeforeEach
    void setUp() {
        UserAccount account = accounts.create("operator-" + UUID.randomUUID() + "@example.test", Role.OPERATOR);
        operator = "Bearer " + accounts.tokenOf(account);
    }

    private ResponseSpec register(String name, String address) {
        return client.post()
                .uri("/api/v1/stores")
                .header("Authorization", operator)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name": "%s", "address": "%s", "latitude": 40.6405, "longitude": -8.6538,
                         "fleetCapacity": 12}
                        """.formatted(name, address))
                .exchange();
    }

    private long storesNamed(String name) {
        return JdbcClient.create(dataSource)
                .sql("SELECT count(*) FROM stores WHERE lower(name) = lower(:name)")
                .param("name", name)
                .query(Long.class)
                .single();
    }

    @Test
    @Requirement("HE-859")
    void whenAStoreIsRegistered_thenItIsStoredWithItsAddressLocationAndCapacity() {
        String name = "Glicínias " + FleetTestData.uniqueCode();

        register("  " + name + " ", "Rua Direita 10, Aveiro").expectStatus().isCreated();

        assertThat(JdbcClient.create(dataSource)
                        .sql("SELECT name, address, latitude, longitude, fleet_capacity FROM stores WHERE name = :name")
                        .param("name", name)
                        .query((row, number) -> row.getString("name") + "|" + row.getString("address") + "|"
                                + row.getDouble("latitude") + "|" + row.getDouble("longitude") + "|"
                                + row.getInt("fleet_capacity"))
                        .single())
                .isEqualTo(name + "|Rua Direita 10, Aveiro|40.6405|-8.6538|12");
    }

    @Test
    @Requirement("HE-859")
    void whenAStoreFromBeforeHE859IsRead_thenItsAddressAndLocationAreNull() {
        // Created with SQL, as the stores of the earlier stories were: no address, no location.
        String name = "Antiga " + FleetTestData.uniqueCode();
        long id = new FleetTestData(dataSource).createStore(name, 10);

        client.get()
                .uri("/api/v1/stores/{id}", id)
                .header("Authorization", operator)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.name")
                .isEqualTo(name)
                .jsonPath("$.fleetCapacity")
                .isEqualTo(10)
                .jsonPath("$.address")
                .value(address -> assertThat(address).isNull())
                .jsonPath("$.latitude")
                .value(latitude -> assertThat(latitude).isNull())
                .jsonPath("$.longitude")
                .value(longitude -> assertThat(longitude).isNull());
    }

    @Test
    @Requirement("HE-859")
    void whenTheNameDiffersOnlyInCase_thenTheSecondStoreIsRefusedAndNotStored() {
        String name = "Glicínias " + FleetTestData.uniqueCode();
        register(name, "Rua Direita 10, Aveiro").expectStatus().isCreated();

        register(name.toUpperCase(), "Avenida Central 1, Aveiro").expectStatus().isEqualTo(409);

        assertThat(storesNamed(name)).isEqualTo(1);
    }

    @Test
    @Requirement("HE-859")
    void whenRegistrationsOfTheSameNameRace_thenOnlyOneStoreIsStored() throws Exception {
        String name = "Glicínias " + FleetTestData.uniqueCode();
        // Fewer requests than the connections of the pool, so that all of them reach the check together.
        int attempts = 8;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> statuses = new ArrayList<>();
        List<Integer> results = new ArrayList<>();

        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            for (int i = 0; i < attempts; i++) {
                statuses.add(pool.submit(() -> {
                    start.await();
                    return register(name, "Rua Direita 10, Aveiro")
                            .returnResult()
                            .getStatus()
                            .value();
                }));
            }
            start.countDown();
            for (Future<Integer> status : statuses) {
                results.add(status.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(results).containsOnly(201, 409).containsOnlyOnce(201);
        assertThat(storesNamed(name)).isEqualTo(1);
    }
}
