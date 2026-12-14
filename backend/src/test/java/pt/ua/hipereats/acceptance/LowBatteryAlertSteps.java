package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.sql.Timestamp;
import java.time.Instant;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Steps of {@code HE-199_low_battery_alert.feature}. The use is the one of {@link EndUseSteps}; its
 * scooter reports through the telemetry use case, as the simulator would, and the courier reads the
 * use through the REST API. The time of the alert is read from the database, which the API does not
 * show.
 */
public class LowBatteryAlertSteps {

    private final EndUseSteps use;
    private final AccountSteps accounts;
    private final RestTestClient client;
    private final JdbcClient jdbc;

    /** When the first alert of the use was raised. */
    private Instant firstAlert;

    public LowBatteryAlertSteps(EndUseSteps use, AccountSteps accounts, RestTestClient client, DataSource dataSource) {
        this.use = use;
        this.accounts = accounts;
        this.client = client;
        this.jdbc = JdbcClient.create(dataSource);
    }

    private Instant alertOfTheUse() {
        return jdbc.sql("SELECT low_battery_at FROM bookings WHERE id = :id")
                .param("id", use.useId())
                .query((row, number) -> {
                    Timestamp at = row.getTimestamp("low_battery_at");
                    return at == null ? null : at.toInstant();
                })
                .single();
    }

    @Given("scooter {string} reported battery {int} % during the use")
    public void scooterReportedBattery(String code, int battery) {
        use.reportDuringTheUse(code, battery);
        firstAlert = alertOfTheUse();
    }

    @When("scooter {string} reports battery {int} % during the use")
    public void scooterReportsBattery(String code, int battery) {
        use.reportDuringTheUse(code, battery);
    }

    @Then("the courier's use shows low battery {word}")
    public void theUseShowsLowBattery(String shown) {
        client.get()
                .uri("/api/v1/bookings/{id}", use.useId())
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.lowBattery")
                .isEqualTo(Boolean.parseBoolean(shown));
    }

    @Then("the alert is still the one of the first low reading")
    public void theAlertIsStillTheFirstOne() {
        assertThat(firstAlert).isNotNull();
        assertThat(alertOfTheUse()).isEqualTo(firstAlert);
    }
}
