package pt.ua.hipereats.adapters.out.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import pt.ua.hipereats.domain.metrics.MetricKind;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/**
 * The technology metrics page (HE-485) and the alerts on the SLOs (HE-478,
 * {@code infra/prometheus/slo-alerts.yml}) measure the same thing with the same limit, so the page
 * never says an SLO is met while its alert fires. The limits themselves come from {@code docs/slos.md}.
 */
class SloAlertsAgreementTest {

    private static final Path ALERTS = Path.of("..", "infra", "prometheus", "slo-alerts.yml");

    /** The alert of each latency SLO whose expression is the page's query with "> limit". */
    private static final Map<PlatformSlo, String> SAME_QUERY_ALERTS = Map.of(
            PlatformSlo.START_USE, "StartUseSlow",
            PlatformSlo.RESERVE, "ReserveSlow",
            PlatformSlo.END_USE, "EndUseSlow",
            PlatformSlo.LOG_IN, "LoginSlow",
            PlatformSlo.OPERATOR_DASHBOARD, "OperatorDashboardSlow",
            PlatformSlo.REPORTS, "ReportsSlow",
            PlatformSlo.TELEMETRY_LAG, "TelemetryLagHigh");

    /** The latency SLO of the same flow as each error SLO of a flow. */
    private static final Map<PlatformSlo, PlatformSlo> FLOW_OF_ERRORS = Map.of(
            PlatformSlo.START_USE_ERRORS, PlatformSlo.START_USE,
            PlatformSlo.RESERVE_ERRORS, PlatformSlo.RESERVE,
            PlatformSlo.END_USE_ERRORS, PlatformSlo.END_USE,
            PlatformSlo.LOG_IN_ERRORS, PlatformSlo.LOG_IN,
            PlatformSlo.AVAILABLE_SCOOTERS_ERRORS, PlatformSlo.AVAILABLE_SCOOTERS,
            PlatformSlo.MY_SHIFT_ERRORS, PlatformSlo.MY_SHIFT);

    private static String alerts;

    @BeforeAll
    static void readTheAlerts() throws IOException {
        alerts = Files.readString(ALERTS);
    }

    /** The expression of an alert, without spaces or line breaks. */
    private static String expressionOf(String alert) {
        int start = alerts.indexOf("- alert: " + alert + "\n");
        assertThat(start).as("alert %s in %s", alert, ALERTS).isNotNegative();
        int expr = alerts.indexOf("expr:", start);
        int end = alerts.indexOf("labels:", expr);
        return compact(alerts.substring(expr + "expr:".length(), end).replace("|\n", "\n"));
    }

    private static String compact(String text) {
        return text.replaceAll("\\s+", "");
    }

    /** The limit as the alerts write it: seconds for durations, a fraction for errors. */
    private static String measuredLimit(PlatformSlo slo) {
        BigDecimal limit = BigDecimal.valueOf(slo.limit());
        BigDecimal measured = switch (slo.kind()) {
            case LATENCY -> limit.movePointLeft(3);
            case SERVER_ERRORS -> limit.movePointLeft(2);
            case TELEMETRY_LAG -> limit;
        };
        return measured.stripTrailingZeros().toPlainString();
    }

    /** The {method="...", uri="..."} selector of a flow in the page's query. */
    private static String selectorOf(PlatformSlo flow) {
        String query = PrometheusPlatformMetrics.query(flow);
        int start = query.indexOf("{method=");
        return query.substring(start, query.indexOf("\"}", start) + 2);
    }

    /** The uri of a {method="...", uri="..."} selector. */
    private static String uriOf(String selector) {
        int start = selector.indexOf("uri=\"") + "uri=\"".length();
        return selector.substring(start, selector.indexOf('"', start));
    }

    @ParameterizedTest
    @EnumSource(
            value = PlatformSlo.class,
            names = {"START_USE", "RESERVE", "END_USE", "LOG_IN", "OPERATOR_DASHBOARD", "REPORTS", "TELEMETRY_LAG"})
    @Requirement("HE-485")
    void whenTheLatencyOfAFlowIsShown_thenItsAlertHasTheSameQueryAndLimit(PlatformSlo slo) {
        assertThat(expressionOf(SAME_QUERY_ALERTS.get(slo)))
                .isEqualTo(compact(PrometheusPlatformMetrics.query(slo)) + ">" + measuredLimit(slo));
    }

    /** CourierQuerySlow checks both queries of the courier at once, one series per uri. */
    @ParameterizedTest
    @EnumSource(
            value = PlatformSlo.class,
            names = {"AVAILABLE_SCOOTERS", "MY_SHIFT"})
    @Requirement("HE-485")
    void whenTheLatencyOfACourierQueryIsShown_thenTheAlertOfTheCourierQueriesCoversItWithTheSameLimit(PlatformSlo slo) {
        String uri = uriOf(selectorOf(slo));

        assertThat(expressionOf("CourierQuerySlow")).contains(uri).endsWith(">" + measuredLimit(slo));
    }

    @ParameterizedTest
    @EnumSource(
            value = PlatformSlo.class,
            names = {
                "START_USE_ERRORS",
                "RESERVE_ERRORS",
                "END_USE_ERRORS",
                "LOG_IN_ERRORS",
                "AVAILABLE_SCOOTERS_ERRORS",
                "MY_SHIFT_ERRORS"
            })
    @Requirement("HE-485")
    void whenTheServerErrorsOfAFlowAreShown_thenTheyAreThoseOfTheFlowAndItsAlertHasTheSameLimit(PlatformSlo slo) {
        PlatformSlo flow = FLOW_OF_ERRORS.get(slo);
        String selector = selectorOf(flow);
        String uri = uriOf(selector).substring("/api/v1/".length()).replace("{id}", "[{]id[}]");

        assertThat(compact(PrometheusPlatformMetrics.query(slo)))
                .contains(compact(selector.substring(0, selector.length() - 1)) + ",status=~\"5..\"}")
                .contains(compact(selector) + "[5m]");
        String alert = expressionOf("FlowServerErrors");
        Matcher flows = Pattern.compile("/api/v1/\\(([^)]*)\\)").matcher(alert);

        assertThat(flows.find()).isTrue();
        assertThat(flows.group(1).split("\\|")).contains(uri);
        assertThat(alert).contains(">" + measuredLimit(slo));
    }

    @ParameterizedTest
    @EnumSource(
            value = PlatformSlo.class,
            names = {"API_SERVER_ERRORS"})
    @Requirement("HE-485")
    void whenTheServerErrorsOfTheApiAreShown_thenTheirAlertCountsTheSameErrorsAndRequestsWithTheSameLimit(
            PlatformSlo slo) {
        String query = compact(PrometheusPlatformMetrics.query(slo));
        String errors = query.substring("(sum(".length(), query.indexOf(")orvector(0))"));
        String requests = query.substring(query.indexOf("/sum(") + "/sum(".length(), query.length() - 1);

        assertThat(slo.kind()).isEqualTo(MetricKind.SERVER_ERRORS);
        assertThat(expressionOf("ApiServerErrors"))
                .contains("sum(" + errors + ")/sum(" + requests + ")>" + measuredLimit(slo));
    }
}
