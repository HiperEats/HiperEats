package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FakePaymentGateway;

/**
 * Steps of {@code HE-204_charge_overtime.feature}. The payment gateway is a fake that records the
 * charges it is asked for; the stored charges are read from the database, and the list of them through
 * the REST API.
 */
public class ChargeSteps {

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final FakePaymentGateway payments;
    private final SeeAvailableScootersSteps fleet;
    private final JdbcClient jdbc;

    /** The response of the last listing of the charges. */
    private ResponseSpec listing;

    public ChargeSteps(
            RestTestClient client,
            AccountSteps accounts,
            FakePaymentGateway payments,
            SeeAvailableScootersSteps fleet,
            DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.payments = payments;
        this.fleet = fleet;
        this.jdbc = JdbcClient.create(dataSource);
    }

    @Before
    public void noChargesAndAPaymentGatewayThatAccepts() {
        payments.reset();
        jdbc.sql("DELETE FROM charges").update();
    }

    @Given("the payment gateway refuses charges")
    public void thePaymentGatewayRefusesCharges() {
        payments.refuseCharges();
    }

    @Given("the payment gateway does not answer")
    public void thePaymentGatewayDoesNotAnswer() {
        payments.doNotAnswer();
    }

    @Then("a charge of € {int} for the overtime is recorded as {word}")
    public void aChargeOfTheOvertimeIsRecordedAs(int euros, String status) {
        assertThat(jdbc.sql("SELECT status FROM charges").query(String.class).list())
                .containsExactly(status);
        assertThat(jdbc.sql("SELECT amount FROM charges")
                        .query(BigDecimal.class)
                        .list())
                .singleElement()
                .satisfies(amount -> assertThat(amount).isEqualByComparingTo(BigDecimal.valueOf(euros)));
    }

    @Then("no charge is recorded for the use")
    public void noChargeIsRecordedForTheUse() {
        assertThat(jdbc.sql("SELECT count(*) FROM charges").query(Long.class).single())
                .isZero();
    }

    @Then("the payment gateway received one charge of € {int}")
    public void thePaymentGatewayReceivedOneCharge(int euros) {
        assertThat(payments.requests())
                .singleElement()
                .satisfies(sent -> assertThat(sent.amount()).isEqualByComparingTo(BigDecimal.valueOf(euros)));
    }

    @Then("the payment gateway received no charge")
    public void thePaymentGatewayReceivedNoCharge() {
        assertThat(payments.requests()).isEmpty();
    }

    @Then("the payment gateway was asked for the charge only once")
    public void thePaymentGatewayWasAskedForTheChargeOnlyOnce() {
        assertThat(payments.requests()).hasSize(1);
    }

    @When("the chain manager lists the charges")
    public void theChainManagerListsTheCharges() {
        listing = list(accounts.accessToken());
    }

    @When("the courier lists the charges")
    public void theCourierListsTheCharges() {
        accounts.lastResponse(list(accounts.accessToken()));
    }

    @Then("the list has a charge of € {int} for the use with status {word}")
    public void theListHasACharge(int euros, String status) {
        listing.expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[0].amount")
                .value(
                        Number.class,
                        amount -> assertThat(new BigDecimal(amount.toString()))
                                .isEqualByComparingTo(BigDecimal.valueOf(euros)))
                .jsonPath("$[0].status")
                .isEqualTo(status);
    }

    @Then("every charge of the list is billed to the chain")
    public void everyChargeOfTheListIsBilledToTheChain() {
        listing.expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[*].chargedTo")
                .value(
                        List.class,
                        chargedTo -> assertThat(chargedTo).isNotEmpty().containsOnly("CHAIN"));
    }

    @Then("the first charge of the list is of type {word} for scooter {string} from store {string}")
    public void theFirstChargeOfTheListIsOf(String type, String scooter, String store) {
        listing.expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[0].type")
                .isEqualTo(type)
                .jsonPath("$[0].scooterCode")
                .isEqualTo(fleet.code(scooter))
                .jsonPath("$[0].storeName")
                .isEqualTo(storeNameOf(store));
    }

    @Then("the first charge of the list has a date")
    public void theFirstChargeOfTheListHasADate() {
        listing.expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[0].createdAt")
                .value(String.class, createdAt -> assertThat(createdAt).isNotBlank());
    }

    @When("the admin lists the charges")
    public void theAdminListsTheCharges() {
        accounts.lastResponse(list(accounts.accessToken()));
    }

    @When("the technician lists the charges")
    public void theTechnicianListsTheCharges() {
        accounts.lastResponse(list(accounts.accessToken()));
    }

    @When("someone without a token lists the charges")
    public void someoneWithoutATokenListsTheCharges() {
        accounts.lastResponse(client.get().uri("/api/v1/charges").exchange());
    }

    /** The name the store of this feature name has in the database; the features name stores by a short name. */
    private String storeNameOf(String featureStore) {
        return jdbc.sql("SELECT name FROM stores WHERE id = :id")
                .param("id", fleet.store(featureStore))
                .query(String.class)
                .single();
    }

    private ResponseSpec list(String token) {
        return client.get()
                .uri("/api/v1/charges")
                .header("Authorization", "Bearer " + token)
                .exchange();
    }
}
