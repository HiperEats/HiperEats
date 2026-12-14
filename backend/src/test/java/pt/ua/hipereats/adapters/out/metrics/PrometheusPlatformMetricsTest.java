package pt.ua.hipereats.adapters.out.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import pt.ua.hipereats.application.PlatformMetricsUnavailableException;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/**
 * How the backend reads the platform metrics from Prometheus (HE-485), against a fake Prometheus
 * that answers its HTTP API ({@code /api/v1/query}). {@code PrometheusPlatformMetricsIT} runs the same
 * queries against a real Prometheus, and {@code SloAlertsAgreementTest} checks them against the alerts.
 */
class PrometheusPlatformMetricsTest {

    private static final Duration DEADLINE = Duration.ofSeconds(2);

    private static final String PARSE_ERROR = """
            {"status": "error", "errorType": "bad_data", "error": "parse error"}
            """;

    private HttpServer prometheus;
    private ExecutorService threads;
    private final List<String> queries = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile String body;
    private volatile Duration delay = Duration.ZERO;
    /** A query that contains this is refused with 400, the others are answered as usual. */
    private volatile String refused;
    /** A query that contains this is answered after the deadline, the others as usual. */
    private volatile String late;

    @BeforeEach
    void startTheFakePrometheus() throws IOException {
        prometheus = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        threads = Executors.newCachedThreadPool();
        prometheus.setExecutor(threads);
        prometheus.createContext("/api/v1/query", exchange -> {
            String raw = exchange.getRequestURI().getRawQuery();
            String query = URLDecoder.decode(raw.substring(raw.indexOf("query=") + 6), StandardCharsets.UTF_8);
            queries.add(query);
            boolean refuse = refused != null && query.contains(refused);
            try {
                Thread.sleep(late != null && query.contains(late) ? DEADLINE.multipliedBy(2) : delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] answer = (refuse ? PARSE_ERROR : body).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(refuse ? 400 : status, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        prometheus.start();
    }

    @AfterEach
    void stopTheFakePrometheus() {
        prometheus.stop(0);
        threads.shutdownNow();
    }

    private PrometheusPlatformMetrics metrics() {
        return new PrometheusPlatformMetrics(
                "http://localhost:" + prometheus.getAddress().getPort(), DEADLINE);
    }

    private OptionalDouble current(PlatformSlo slo) {
        return metrics().current(List.of(slo)).get(slo);
    }

    private static String vector(String value) {
        return """
                {"status": "success", "data": {"resultType": "vector",
                  "result": [{"metric": {}, "value": [1765553400.123, "%s"]}]}}
                """.formatted(value);
    }

    @Test
    @Requirement("HE-485")
    void whenPrometheusHasAValue_thenItIsTheCurrentValueOfTheSlo() {
        body = vector("0.4321");

        assertThat(current(PlatformSlo.START_USE)).hasValue(0.4321);
    }

    @Test
    @Requirement("HE-485")
    void whenALatencyIsRead_thenThePrometheusQueryIsTheP95OfItsFlowInTheLastFiveMinutes() {
        body = vector("0.1");

        current(PlatformSlo.START_USE);

        assertThat(queries)
                .containsExactly("histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket"
                        + "{method=\"POST\", uri=\"/api/v1/bookings\"}[5m])))");
    }

    /**
     * SLO4 covers the reports too: every GET of /api/v1/reports/... together, except this page, which
     * waits for Prometheus (up to 5 s): opening it must not make the reports look slow.
     */
    @Test
    @Requirement("HE-485")
    void whenTheLatencyOfTheReportsIsRead_thenTheQueryTakesEveryReportButThisPage() {
        body = vector("0.1");

        current(PlatformSlo.REPORTS);

        assertThat(queries)
                .containsExactly("histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket"
                        + "{method=\"GET\", uri=~\"/api/v1/reports/.*\", uri!=\"/api/v1/reports/performance\"}[5m])))");
    }

    @Test
    @Requirement("HE-485")
    void whenTheTelemetryLagIsRead_thenThePrometheusQueryIsItsP95InTheLastFiveMinutes() {
        body = vector("1.2");

        current(PlatformSlo.TELEMETRY_LAG);

        assertThat(queries)
                .containsExactly(
                        "histogram_quantile(0.95, sum by (le) (rate(hipereats_telemetry_lag_seconds_bucket[5m])))");
    }

    /** Without "or vector(0)", a flow with requests and no 5xx would have no value instead of 0 %. */
    @Test
    @Requirement("HE-485")
    void whenTheServerErrorsOfAFlowAreRead_thenTheQueryIsTheShareOf5xxOfThatFlowWithNoErrorAsZero() {
        body = vector("0");

        current(PlatformSlo.LOG_IN_ERRORS);

        assertThat(queries)
                .containsExactly(
                        "(sum(rate(http_server_requests_seconds_count{method=\"POST\", "
                                + "uri=\"/api/v1/sessions\", status=~\"5..\"}[5m])) or vector(0)) / "
                                + "sum(rate(http_server_requests_seconds_count{method=\"POST\", uri=\"/api/v1/sessions\"}[5m]))");
    }

    /**
     * The errors of the whole API leave out the metrics, the health and the 503 of this page: when
     * Prometheus is down the page answers 503 itself, and that is not an error of the platform's users.
     * Any other answer of the page counts, so a 500 of the page is still an error of the API.
     */
    @Test
    @Requirement("HE-485")
    void whenTheServerErrorsOfTheApiAreRead_thenTheQueryLeavesOutTheMetricsTheHealthAndOnlyThe503OfThisPage() {
        body = vector("0");

        current(PlatformSlo.API_SERVER_ERRORS);

        String api = "uri!~\"/actuator.*|/healthz|/api/v1/reports/performance\"";
        String page = "uri=\"/api/v1/reports/performance\", status!=\"503\"";
        assertThat(queries)
                .containsExactly("(sum(rate(http_server_requests_seconds_count{" + api + ", status=~\"5..\"}[5m])"
                        + " or rate(http_server_requests_seconds_count{" + page + ", status=~\"5..\"}[5m]))"
                        + " or vector(0)) / sum(rate(http_server_requests_seconds_count{" + api + "}[5m])"
                        + " or rate(http_server_requests_seconds_count{" + page + "}[5m]))");
    }

    @Test
    @Requirement("HE-485")
    void whenEverySloIsRead_thenEachHasItsOwnQueryAndAValue() {
        body = vector("0.1");

        Map<PlatformSlo, OptionalDouble> values = metrics().current(List.of(PlatformSlo.values()));

        assertThat(queries).doesNotHaveDuplicates().hasSize(PlatformSlo.values().length);
        assertThat(values).containsOnlyKeys(PlatformSlo.values());
    }

    /** One slow query must not add up: 16 queries of 300 ms each take about 300 ms together. */
    @Test
    @Requirement("HE-485")
    void whenEverySloIsRead_thenTheQueriesRunAtTheSameTime() {
        body = vector("0.1");
        delay = Duration.ofMillis(300);

        long start = System.nanoTime();
        metrics().current(List.of(PlatformSlo.values()));
        Duration took = Duration.ofNanos(System.nanoTime() - start);

        assertThat(took).isLessThan(Duration.ofMillis(300L * PlatformSlo.values().length / 2));
    }

    @Test
    @Requirement("HE-485")
    void whenPrometheusAnswersAfterTheDeadline_thenTheMetricsAreUnavailableWithoutWaitingForIt() {
        body = vector("0.1");
        delay = Duration.ofSeconds(4);

        long start = System.nanoTime();
        assertThatThrownBy(() -> metrics().current(List.of(PlatformSlo.values())))
                .isInstanceOf(PlatformMetricsUnavailableException.class);
        Duration took = Duration.ofNanos(System.nanoTime() - start);

        assertThat(took).isLessThan(DEADLINE.plusSeconds(1));
    }

    /** One query that fails must not hide the other 15: only its SLO has no value. */
    @Test
    @Requirement("HE-485")
    void whenPrometheusRefusesOneQuery_thenOnlyThatSloHasNoValue() {
        body = vector("0.1");
        refused = "seconds_bucket{method=\"POST\", uri=\"/api/v1/sessions\"}";

        Map<PlatformSlo, OptionalDouble> values = metrics().current(List.of(PlatformSlo.values()));

        assertThat(values).containsOnlyKeys(PlatformSlo.values());
        assertThat(values.get(PlatformSlo.LOG_IN)).isEmpty();
        assertThat(values.get(PlatformSlo.START_USE)).hasValue(0.1);
        assertThat(values.values().stream().filter(OptionalDouble::isEmpty)).hasSize(1);
    }

    @Test
    @Requirement("HE-485")
    void whenOneQueryAnswersAfterTheDeadline_thenOnlyThatSloHasNoValueWithoutWaitingForIt() {
        body = vector("0.1");
        late = "hipereats_telemetry_lag_seconds_bucket";

        long start = System.nanoTime();
        Map<PlatformSlo, OptionalDouble> values = metrics().current(List.of(PlatformSlo.values()));
        Duration took = Duration.ofNanos(System.nanoTime() - start);

        assertThat(values.get(PlatformSlo.TELEMETRY_LAG)).isEmpty();
        assertThat(values.get(PlatformSlo.START_USE)).hasValue(0.1);
        assertThat(took).isLessThan(DEADLINE.plusSeconds(1));
    }

    @Test
    @Requirement("HE-485")
    void whenPrometheusHasNoSeriesForTheQuery_thenTheSloHasNoValue() {
        body = """
                {"status": "success", "data": {"resultType": "vector", "result": []}}
                """;

        assertThat(current(PlatformSlo.LOG_IN)).isEmpty();
    }

    /** histogram_quantile gives NaN when no request was made in the window. */
    @Test
    @Requirement("HE-485")
    void whenPrometheusAnswersNotANumber_thenTheSloHasNoValue() {
        body = vector("NaN");

        assertThat(current(PlatformSlo.LOG_IN)).isEmpty();
    }

    /** When every query fails there is nothing to show: the page says the metrics cannot be read. */
    @Test
    @Requirement("HE-485")
    void whenPrometheusAnswersAnError_thenTheMetricsAreUnavailable() {
        status = 400;
        body = PARSE_ERROR;

        assertThatThrownBy(() -> current(PlatformSlo.LOG_IN)).isInstanceOf(PlatformMetricsUnavailableException.class);
    }

    @Test
    @Requirement("HE-485")
    void whenPrometheusFails_thenTheMetricsAreUnavailable() {
        status = 503;
        body = "Service Unavailable";

        assertThatThrownBy(() -> current(PlatformSlo.LOG_IN)).isInstanceOf(PlatformMetricsUnavailableException.class);
    }

    @Test
    @Requirement("HE-485")
    void whenPrometheusCannotBeReached_thenTheMetricsAreUnavailable() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        PrometheusPlatformMetrics unreachable =
                new PrometheusPlatformMetrics("http://localhost:" + closedPort, DEADLINE);

        assertThatThrownBy(() -> unreachable.current(List.of(PlatformSlo.LOG_IN)))
                .isInstanceOf(PlatformMetricsUnavailableException.class);
    }

    /** Only production has a Prometheus: elsewhere PROMETHEUS_URL is not set, and nothing is asked of another host. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @Requirement("HE-485")
    void whenNoPrometheusIsConfigured_thenTheMetricsAreUnavailableAndNoQueryIsSent(String url) {
        PrometheusPlatformMetrics notConfigured = new PrometheusPlatformMetrics(url, DEADLINE);

        assertThatThrownBy(() -> notConfigured.current(List.of(PlatformSlo.LOG_IN)))
                .isInstanceOf(PlatformMetricsUnavailableException.class)
                .hasMessageContaining("PROMETHEUS_URL");
        assertThat(queries).isEmpty();
    }
}
