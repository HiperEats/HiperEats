package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.Before;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FakePlatformMetrics;
import pt.ua.hipereats.adapters.in.web.PerformanceReportController;
import pt.ua.hipereats.domain.metrics.MetricKind;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/**
 * Steps of {@code HE-485_see_technology_metrics.feature}. The platform metrics come from
 * {@link FakePlatformMetrics} in place of Prometheus; the steps give the values in the unit of the
 * page (ms, %, s) and the fake keeps them in the unit of Prometheus (seconds, a fraction).
 */
public class TechnologyMetricsSteps {

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final FakePlatformMetrics platformMetrics;

    private ResponseSpec response;
    private Map<String, Object> body;

    public TechnologyMetricsSteps(RestTestClient client, AccountSteps accounts, FakePlatformMetrics platformMetrics) {
        this.client = client;
        this.accounts = accounts;
        this.platformMetrics = platformMetrics;
    }

    @Before
    public void noMetricsYet() {
        platformMetrics.reset();
    }

    @ParameterType("latency|server errors|telemetry lag")
    public MetricKind metricKind(String kind) {
        return MetricKind.valueOf(kind.toUpperCase(Locale.ROOT).replace(' ', '_'));
    }

    @ParameterType("ms|%|s")
    public String metricUnit(String unit) {
        return unit;
    }

    @ParameterType("within its SLO|above its SLO")
    public boolean sloResult(String result) {
        return result.equals("above its SLO");
    }

    /** The SLO of this kind whose row on the page has this name. */
    private static PlatformSlo slo(MetricKind kind, String name) {
        return Arrays.stream(PlatformSlo.values())
                .filter(slo -> slo.kind() == kind
                        && PerformanceReportController.nameOf(slo).equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No " + kind + " named " + name));
    }

    /** From the unit of the page to the unit of Prometheus. */
    private static double measured(double value, String unit) {
        return switch (unit) {
            case "ms" -> value / 1000;
            case "%" -> value / 100;
            case "s" -> value;
            default -> throw new IllegalArgumentException("Unknown unit: " + unit);
        };
    }

    @Given("the {metricKind} of {string} is/are {double} {metricUnit}")
    public void theMetricIs(MetricKind kind, String name, double value, String unit) {
        assertThat(kind.unit()).as("unit of the %s", kind).isEqualTo(unit);
        platformMetrics.measure(slo(kind, name), measured(value, unit));
    }

    @Given("the {metricKind} of {string} had no requests")
    public void theMetricHasNoValueYet(MetricKind kind, String name) {
        slo(kind, name);
    }

    @Given("the platform metrics cannot be read")
    public void theMetricsCannotBeRead() {
        platformMetrics.becomeUnavailable();
    }

    @When("the user opens the technology metrics")
    public void theUserOpensTheTechnologyMetrics() {
        body = null;
        response = client.get()
                .uri("/api/v1/reports/performance")
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange();
    }

    private Map<String, Object> body() {
        if (body == null) {
            body = response.expectStatus()
                    .isOk()
                    .returnResult(new ParameterizedTypeReference<Map<String, Object>>() {})
                    .getResponseBody();
        }
        return body;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> metric(MetricKind kind, String name) {
        String id = slo(kind, name).name();
        return ((List<Map<String, Object>>) body().get("metrics"))
                .stream()
                        .filter(metric -> id.equals(metric.get("id")))
                        .findFirst()
                        .orElseThrow(() -> new AssertionError("No metric " + id));
    }

    @Then("the {metricKind} of {string} show(s) {double} {metricUnit} against {word}, at most {double} {metricUnit}")
    public void theMetricShows(
            MetricKind kind, String name, double value, String unit, String slo, double limit, String limitUnit) {
        Map<String, Object> metric = metric(kind, name);
        assertThat(metric.get("name")).isEqualTo(name);
        assertThat(((Number) metric.get("value")).doubleValue()).isEqualTo(value);
        assertThat(metric.get("unit")).isEqualTo(unit);
        assertThat(metric.get("slo")).isEqualTo(slo);
        assertThat(((Number) metric.get("limit")).doubleValue()).isEqualTo(limit);
        assertThat(limitUnit).isEqualTo(unit);
    }

    @Then("the {metricKind} of {string} is {sloResult}")
    public void theMetricIsAboveOrWithin(MetricKind kind, String name, boolean above) {
        assertThat(metric(kind, name).get("aboveSlo")).isEqualTo(above);
    }

    @Then("the {metricKind} of {string} has no value")
    public void theMetricHasNoValue(MetricKind kind, String name) {
        Map<String, Object> metric = metric(kind, name);
        assertThat(metric).containsKey("value");
        assertThat(metric.get("value")).isNull();
    }

    @Then("the metrics are over the last {int} minutes")
    public void theMetricsAreOverTheLast(int minutes) {
        assertThat(body().get("windowMinutes")).isEqualTo(minutes);
    }

    @Then("the technology metrics are unavailable")
    public void theMetricsAreUnavailable() {
        response.expectStatus()
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectBody()
                .jsonPath("$.detail")
                .isEqualTo("The platform metrics cannot be read right now. Try again in a few seconds.");
    }

    @Then("the technology metrics request is {word}")
    public void theRequestIs(String result) {
        switch (result) {
            case "allowed" -> response.expectStatus().isOk();
            case "forbidden" -> response.expectStatus().isEqualTo(HttpStatus.FORBIDDEN);
            default -> throw new IllegalArgumentException("Unknown result: " + result);
        }
    }
}
