package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.TestClock;

/** The list of scooters with an unacknowledged unlock command (HE-63, BR12). */
public class UnacknowledgedUnlocksSteps {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String UNLOCK_PENDING = "/api/v1/scooters?unlockPending=true";

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final SeeAvailableScootersSteps fleet;
    private final TestClock clock;

    private final JdbcClient jdbc;

    private ResponseSpec response;

    /** A scooter on the list, as the API answers it. */
    private record Listed(String scooterCode, long storeId, String storeName, Instant firstSentAt) {}

    public UnacknowledgedUnlocksSteps(
            RestTestClient client,
            AccountSteps accounts,
            SeeAvailableScootersSteps fleet,
            TestClock clock,
            DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
        this.client = client;
        this.accounts = accounts;
        this.fleet = fleet;
        this.clock = clock;
    }

    @When("the user opens the list of unacknowledged unlock commands")
    public void theUserOpensTheList() {
        response = client.get()
                .uri(UNLOCK_PENDING)
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange();
        accounts.lastResponse(response);
    }

    @When("a client opens the list of unacknowledged unlock commands without logging in")
    public void aClientOpensTheListWithoutLoggingIn() {
        accounts.lastResponse(client.get().uri(UNLOCK_PENDING).exchange());
    }

    private List<Listed> listedWithCode(String featureCode) {
        Listed[] all =
                response.expectStatus().isOk().returnResult(Listed[].class).getResponseBody();
        return Arrays.stream(all)
                .filter(scooter -> scooter.scooterCode().equals(fleet.code(featureCode)))
                .toList();
    }

    @Then("scooter {string} is listed with store {string} and the command first sent at {time}")
    public void theScooterIsListed(String featureCode, String store, LocalTime firstSent) {
        Instant firstSentAt = clock.today().atTime(firstSent).atZone(LISBON).toInstant();
        assertThat(listedWithCode(featureCode)).singleElement().satisfies(scooter -> {
            assertThat(scooter.storeId()).isEqualTo(fleet.store(store));
            assertThat(scooter.storeName()).isEqualTo(storeNameOf(fleet.store(store)));
            assertThat(scooter.firstSentAt()).isEqualTo(firstSentAt);
        });
    }

    private String storeNameOf(long storeId) {
        return jdbc.sql("SELECT name FROM stores WHERE id = :id")
                .param("id", storeId)
                .query(String.class)
                .single();
    }

    @Then("scooter {string} is not listed")
    public void theScooterIsNotListed(String featureCode) {
        assertThat(listedWithCode(featureCode)).isEmpty();
    }
}
