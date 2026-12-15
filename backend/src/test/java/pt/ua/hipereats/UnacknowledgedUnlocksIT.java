package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * The scooters with an unacknowledged unlock command (HE-63, BR12), on the whole application and a real
 * PostgreSQL. The database is shared, so each test looks only at the scooters of its own store.
 */
@IntegrationTest
class UnacknowledgedUnlocksIT {

    private static final Instant NOON = Instant.parse("2026-12-14T12:00:00Z");

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    private FleetTestData data;
    private JdbcClient jdbc;
    private String storeName;
    private long store;

    /** A scooter on the list, as the API answers it. */
    private record Listed(String scooterCode, long storeId, String storeName, Instant firstSentAt) {}

    @BeforeEach
    void aStore() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        storeName = "Store " + UUID.randomUUID();
        store = data.createStore(storeName, 10);
    }

    private String aScooter() {
        return data.addScooter(store, ScooterState.IN_USE);
    }

    private void command(String scooter, String status, Instant firstSentAt) {
        command(scooter, status, firstSentAt, 3);
    }

    private void command(String scooter, String status, Instant firstSentAt, int attempts) {
        jdbc.sql("INSERT INTO unlock_commands"
                        + " (scooter_code, command_id, first_sent_at, last_sent_at, attempts, status)"
                        + " VALUES (:scooter, :id, :first, :last, :attempts, :status)")
                .param("attempts", attempts)
                .param("scooter", scooter)
                .param("id", UUID.randomUUID().toString())
                .param("first", Timestamp.from(firstSentAt))
                .param("last", Timestamp.from(firstSentAt.plusSeconds(10L * (attempts - 1))))
                .param("status", status)
                .update();
    }

    /** The listed scooters of the store of the test, in the order of the answer. */
    private List<Listed> listed() {
        return listedAll().stream()
                .filter(scooter -> scooter.storeName().equals(storeName))
                .toList();
    }

    /** Every listed scooter, of every store, in the order of the answer. */
    private List<Listed> listedAll() {
        String token =
                accounts.tokenOf(accounts.create("operator-" + UUID.randomUUID() + "@example.test", Role.OPERATOR));
        Listed[] all = client.get()
                .uri("/api/v1/scooters?unlockPending=true")
                .header("Authorization", "Bearer " + token)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(Listed[].class)
                .getResponseBody();
        return Arrays.asList(all);
    }

    @Test
    @Requirement("HE-63")
    @DisplayName("BR12: a scooter whose unlock command stayed unacknowledged is listed with its store and first send")
    void whenACommandStaysUnacknowledged_thenItsScooterIsListedWithItsStoreAndFirstSend() {
        String scooter = aScooter();
        command(scooter, "UNACKNOWLEDGED", NOON);

        assertThat(listed()).containsExactly(new Listed(scooter, store, storeName, NOON));
    }

    @Test
    @Requirement("HE-63")
    @DisplayName("BR12: a command still waiting, or acknowledged, is not listed")
    void whenACommandIsPendingOrAcknowledged_thenItsScooterIsNotListed() {
        command(aScooter(), "PENDING", NOON, 1);
        command(aScooter(), "ACKNOWLEDGED", NOON, 1);

        assertThat(listed()).isEmpty();
    }

    @Test
    @Requirement("HE-63")
    @DisplayName("BR12: a scooter whose latest command was acknowledged leaves the list, despite an older one")
    void whenALaterCommandIsAcknowledged_thenTheScooterIsNotListed() {
        String scooter = aScooter();
        command(scooter, "UNACKNOWLEDGED", NOON);
        command(scooter, "ACKNOWLEDGED", NOON.plusSeconds(3600));

        assertThat(listed()).isEmpty();
    }

    @Test
    @Requirement("HE-63")
    @DisplayName("BR12: a scooter is listed once, with its latest unacknowledged command")
    void whenTheLatestCommandIsUnacknowledged_thenTheScooterIsListedOnceWithIt() {
        String scooter = aScooter();
        command(scooter, "ACKNOWLEDGED", NOON);
        command(scooter, "UNACKNOWLEDGED", NOON.plusSeconds(3600));

        assertThat(listed())
                .extracting(Listed::scooterCode, Listed::firstSentAt)
                .containsExactly(tuple(scooter, NOON.plusSeconds(3600)));
    }

    @Test
    @Requirement("HE-63")
    @DisplayName("BR12: a scooter given up twice is listed once, with its later command")
    void whenTwoCommandsOfAScooterAreUnacknowledged_thenTheScooterIsListedOnceWithTheLaterOne() {
        String scooter = aScooter();
        command(scooter, "UNACKNOWLEDGED", NOON);
        command(scooter, "UNACKNOWLEDGED", NOON.plusSeconds(3600));

        assertThat(listed())
                .extracting(Listed::scooterCode, Listed::firstSentAt)
                .containsExactly(tuple(scooter, NOON.plusSeconds(3600)));
    }

    @Test
    @Requirement("HE-63")
    @DisplayName("BR12: the scooter that has waited longest comes first")
    void whenSeveralScootersAreListed_thenTheLongestWaitingComesFirst() {
        String later = aScooter();
        String earlier = aScooter();
        command(later, "UNACKNOWLEDGED", NOON.plusSeconds(60));
        command(earlier, "UNACKNOWLEDGED", NOON);

        assertThat(listed()).extracting(Listed::scooterCode).containsExactly(earlier, later);
    }

    @Test
    @Requirement("HE-63")
    @DisplayName(
            "BR12: a scooter whose latest command is still waiting is not listed, despite an older unacknowledged one")
    void whenALaterCommandIsStillPending_thenTheScooterIsNotListed() {
        String scooter = aScooter();
        command(scooter, "UNACKNOWLEDGED", NOON);
        command(scooter, "PENDING", NOON.plusSeconds(3600), 1);

        assertThat(listed()).isEmpty();
    }

    @Test
    @Requirement("HE-63")
    @DisplayName("BR12: of two scooters that have waited as long, the one with the lower code comes first")
    void whenTwoCommandsWereFirstSentAtTheSameTime_thenTheScootersAreOrderedByCode() {
        String first = aScooter();
        String second = aScooter();
        command(first, "UNACKNOWLEDGED", NOON);
        command(second, "UNACKNOWLEDGED", NOON);

        assertThat(listed())
                .extracting(Listed::scooterCode)
                .containsExactlyElementsOf(Stream.of(first, second).sorted().toList());
    }

    @Test
    @Requirement("HE-63")
    @DisplayName("BR12: each scooter is listed with its own store")
    void whenScootersOfTwoStoresAreListed_thenEachShowsItsOwnStore() {
        String otherStoreName = "Store " + UUID.randomUUID();
        long otherStore = data.createStore(otherStoreName, 10);
        String here = aScooter();
        String there = data.addScooter(otherStore, ScooterState.IN_USE);
        command(here, "UNACKNOWLEDGED", NOON);
        command(there, "UNACKNOWLEDGED", NOON);

        assertThat(listedAll())
                .filteredOn(scooter -> List.of(here, there).contains(scooter.scooterCode()))
                .extracting(Listed::scooterCode, Listed::storeId, Listed::storeName)
                .containsExactlyInAnyOrder(tuple(here, store, storeName), tuple(there, otherStore, otherStoreName));
    }
}
