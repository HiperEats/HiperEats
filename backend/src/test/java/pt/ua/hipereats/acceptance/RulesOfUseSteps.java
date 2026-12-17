package pt.ua.hipereats.acceptance;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.domain.account.Role;

/**
 * Steps of {@code HE-483_define_rules_of_use.feature}. The chain manager of the scenario has its own account and
 * token, so that the courier logged in by other steps keeps its own. The changes of the rules are kept in the
 * database shared by the whole run: every scenario starts and ends with none, so the other features run with the
 * configured values.
 */
public class RulesOfUseSteps {

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final TestAccounts testAccounts;
    private final JdbcClient jdbc;

    private String chainManagerToken;
    private ResponseSpec response;

    public RulesOfUseSteps(
            RestTestClient client, AccountSteps accounts, TestAccounts testAccounts, DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.jdbc = JdbcClient.create(dataSource);
    }

    @Before
    public void noChangeOfTheRules() {
        jdbc.sql("DELETE FROM rules_of_use").update();
        chainManagerToken = null;
    }

    @After
    public void backToTheConfiguredRules() {
        jdbc.sql("DELETE FROM rules_of_use").update();
    }

    private String chainManager() {
        if (chainManagerToken == null) {
            String email = "chain-manager-" + UUID.randomUUID() + "@example.test";
            testAccounts.create(email, TestAccounts.PASSWORD, Role.CHAIN_MANAGER);
            chainManagerToken = client.post()
                    .uri("/api/v1/sessions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("email", email, "password", TestAccounts.PASSWORD))
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .returnResult(AccountSteps.SessionBody.class)
                    .getResponseBody()
                    .accessToken();
        }
        return chainManagerToken;
    }

    private ResponseSpec read(String token) {
        return client.get()
                .uri("/api/v1/rules")
                .header("Authorization", "Bearer " + token)
                .exchange();
    }

    private ResponseSpec change(String token, Map<String, Object> body) {
        return client.put()
                .uri("/api/v1/rules")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange();
    }

    private static Map<String, Object> rules(int minutes, int percent) {
        return Map.of("reservationValidityMinutes", minutes, "lowBatteryAlertLevelPercent", percent);
    }

    private void assertRules(ResponseSpec spec, int minutes, int percent) {
        spec.expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.reservationValidityMinutes")
                .isEqualTo(minutes)
                .jsonPath("$.lowBatteryAlertLevelPercent")
                .isEqualTo(percent);
    }

    @Given("the chain manager changed the rules of use to {int} minutes and {int} %")
    public void theChainManagerChangedTheRules(int minutes, int percent) {
        change(chainManager(), rules(minutes, percent)).expectStatus().isOk();
    }

    @When("the chain manager reads the rules of use")
    public void theChainManagerReadsTheRules() {
        response = read(chainManager());
    }

    @When("the chain manager changes the rules of use to {int} minutes and {int} %")
    public void theChainManagerChangesTheRules(int minutes, int percent) {
        response = change(chainManager(), rules(minutes, percent));
    }

    @When("the chain manager changes the rules of use without the alert level")
    public void theChainManagerChangesTheRulesWithoutTheAlertLevel() {
        response = change(chainManager(), Map.of("reservationValidityMinutes", 10));
    }

    @When("the user reads the rules of use")
    public void theUserReadsTheRules() {
        accounts.lastResponse(read(accounts.accessToken()));
    }

    @When("the user changes the rules of use to {int} minutes and {int} %")
    public void theUserChangesTheRules(int minutes, int percent) {
        accounts.lastResponse(change(accounts.accessToken(), rules(minutes, percent)));
    }

    @When("someone without a token reads the rules of use")
    public void someoneWithoutATokenReadsTheRules() {
        accounts.lastResponse(client.get().uri("/api/v1/rules").exchange());
    }

    @Then("the rules of use are {int} minutes and {int} %")
    public void theRulesAre(int minutes, int percent) {
        assertRules(response, minutes, percent);
    }

    @Then("the chain manager reads the rules of use again and they are {int} minutes and {int} %")
    public void theChainManagerReadsTheRulesAgain(int minutes, int percent) {
        assertRules(read(chainManager()), minutes, percent);
    }

    @Then("the rules of use are still {int} minutes and {int} %")
    public void theRulesAreStill(int minutes, int percent) {
        assertRules(read(chainManager()), minutes, percent);
    }

    @Then("the change is refused as invalid")
    public void theChangeIsRefusedAsInvalid() {
        response.expectStatus().isBadRequest();
    }
}
