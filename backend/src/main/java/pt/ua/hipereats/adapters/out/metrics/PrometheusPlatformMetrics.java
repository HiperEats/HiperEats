package pt.ua.hipereats.adapters.out.metrics;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import pt.ua.hipereats.application.PlatformMetricsUnavailableException;
import pt.ua.hipereats.application.port.out.PlatformMetricsSource;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/**
 * Reads the platform metrics from the HTTP API of Prometheus (HE-485): one instant query
 * ({@code /api/v1/query}) per SLO, all at the same time and within one deadline, with the
 * expressions of the alerts in {@code infra/prometheus/slo-alerts.yml} (HE-478), so the page and the
 * alerts agree ({@code SloAlertsAgreementTest}).
 *
 * <p>A query that fails or does not answer in time leaves only its SLO without a value; the metrics
 * are unavailable when none can be read.
 *
 * <p>Prometheus runs only in production ({@code docker-compose.prod.yml} sets {@code PROMETHEUS_URL}).
 * Elsewhere the URL is empty and the metrics are unavailable at once, without asking any host.
 */
@Component
public class PrometheusPlatformMetrics implements PlatformMetricsSource {

    private static final Logger log = LoggerFactory.getLogger(PrometheusPlatformMetrics.class);

    /** The longest the page waits for all the queries together. */
    static final Duration DEADLINE = Duration.ofSeconds(5);

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);

    private static final String WINDOW = "[" + WINDOW_MINUTES + "m]";

    private static final String THIS_PAGE = "/api/v1/reports/performance";

    /**
     * The requests of the API, in two parts: those not for the metrics, the health or this page, and
     * those of this page except its 503, which it answers itself while Prometheus is down (as in the
     * alert ApiServerErrors). A 500 of this page is still an error of the API.
     */
    private static final String API_REQUESTS = "uri!~\"/actuator.*|/healthz|" + THIS_PAGE + "\"";

    private static final String THIS_PAGE_ANSWERED = "uri=\"" + THIS_PAGE + "\", status!=\"503\"";

    private final RestClient http;
    private final Duration timeLimit;

    @Autowired
    public PrometheusPlatformMetrics(@Value("${hipereats.metrics.prometheus-url:}") String prometheusUrl) {
        this(prometheusUrl, DEADLINE);
    }

    PrometheusPlatformMetrics(String prometheusUrl, Duration deadline) {
        this.timeLimit = deadline;
        if (prometheusUrl == null || prometheusUrl.isBlank()) {
            this.http = null;
            return;
        }
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        requests.setReadTimeout(deadline);
        this.http = RestClient.builder()
                .baseUrl(prometheusUrl.strip())
                .requestFactory(requests)
                .build();
    }

    @Override
    public Map<PlatformSlo, OptionalDouble> current(List<PlatformSlo> slos) {
        if (http == null) {
            throw new PlatformMetricsUnavailableException(
                    "No Prometheus is configured: set PROMETHEUS_URL (only production has one)", null);
        }
        long deadlineNanos = System.nanoTime() + timeLimit.toNanos();
        try (ExecutorService queries = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                Map<PlatformSlo, Future<OptionalDouble>> pending = new EnumMap<>(PlatformSlo.class);
                for (PlatformSlo slo : slos) {
                    pending.put(slo, queries.submit(() -> read(slo)));
                }
                Map<PlatformSlo, OptionalDouble> values = new EnumMap<>(PlatformSlo.class);
                PlatformMetricsUnavailableException failure = null;
                int failed = 0;
                for (Map.Entry<PlatformSlo, Future<OptionalDouble>> entry : pending.entrySet()) {
                    long left = Math.max(0, deadlineNanos - System.nanoTime());
                    try {
                        values.put(entry.getKey(), entry.getValue().get(left, TimeUnit.NANOSECONDS));
                    } catch (ExecutionException | TimeoutException e) {
                        failure = unavailable(e);
                        failed++;
                        log.warn("Platform metric {} not read: {}", entry.getKey(), failure.getMessage());
                        values.put(entry.getKey(), OptionalDouble.empty());
                    }
                }
                if (failure != null && failed == pending.size()) {
                    throw failure;
                }
                return values;
            } finally {
                // Interrupts the queries still running, so close() does not wait for their answers.
                queries.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlatformMetricsUnavailableException("Interrupted while reading Prometheus", e);
        }
    }

    private PlatformMetricsUnavailableException unavailable(Exception failed) {
        if (failed instanceof TimeoutException) {
            return new PlatformMetricsUnavailableException("Prometheus did not answer within " + timeLimit, failed);
        }
        if (failed.getCause() instanceof PlatformMetricsUnavailableException unavailable) {
            return unavailable;
        }
        return new PlatformMetricsUnavailableException("Prometheus could not be read", failed.getCause());
    }

    private OptionalDouble read(PlatformSlo slo) {
        QueryResponse response;
        try {
            response = http.get()
                    .uri(uri -> uri.path("/api/v1/query")
                            .queryParam("query", "{query}")
                            .build(query(slo)))
                    .retrieve()
                    .body(QueryResponse.class);
        } catch (RestClientException e) {
            throw new PlatformMetricsUnavailableException("Prometheus could not be read", e);
        }
        if (response == null || !"success".equals(response.status()) || response.data() == null) {
            throw new PlatformMetricsUnavailableException(
                    "Prometheus refused the query: " + (response == null ? "no answer" : response.error()), null);
        }
        return valueOf(response.data().result());
    }

    /** The first sample of the vector; none, or not a number (no requests in the window), is no value. */
    private static OptionalDouble valueOf(List<Sample> result) {
        if (result == null || result.isEmpty()) {
            return OptionalDouble.empty();
        }
        List<Object> pair = result.getFirst().value();
        if (pair == null || pair.size() < 2) {
            return OptionalDouble.empty();
        }
        double value;
        try {
            value = Double.parseDouble(String.valueOf(pair.get(1)));
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
        return Double.isFinite(value) ? OptionalDouble.of(value) : OptionalDouble.empty();
    }

    /** The PromQL of each SLO, as in the alerts of HE-478. */
    static String query(PlatformSlo slo) {
        return switch (slo) {
            case START_USE -> p95Latency(START_USE_REQUESTS);
            case RESERVE -> p95Latency(RESERVE_REQUESTS);
            case END_USE -> p95Latency(END_USE_REQUESTS);
            case LOG_IN -> p95Latency(LOG_IN_REQUESTS);
            case AVAILABLE_SCOOTERS -> p95Latency(AVAILABLE_SCOOTERS_REQUESTS);
            case MY_SHIFT -> p95Latency(MY_SHIFT_REQUESTS);
            case OPERATOR_DASHBOARD -> p95Latency("method=\"GET\", uri=\"/api/v1/stores/fleet-state\"");
            case REPORTS -> p95Latency("method=\"GET\", uri=~\"/api/v1/reports/.*\", uri!=\"" + THIS_PAGE + "\"");
            case START_USE_ERRORS -> serverErrors(START_USE_REQUESTS);
            case RESERVE_ERRORS -> serverErrors(RESERVE_REQUESTS);
            case END_USE_ERRORS -> serverErrors(END_USE_REQUESTS);
            case LOG_IN_ERRORS -> serverErrors(LOG_IN_REQUESTS);
            case AVAILABLE_SCOOTERS_ERRORS -> serverErrors(AVAILABLE_SCOOTERS_REQUESTS);
            case MY_SHIFT_ERRORS -> serverErrors(MY_SHIFT_REQUESTS);
            case API_SERVER_ERRORS -> apiServerErrors();
            case TELEMETRY_LAG ->
                "histogram_quantile(0.95, sum by (le) (rate(hipereats_telemetry_lag_seconds_bucket" + WINDOW + ")))";
        };
    }

    private static final String START_USE_REQUESTS = "method=\"POST\", uri=\"/api/v1/bookings\"";
    private static final String RESERVE_REQUESTS = "method=\"POST\", uri=\"/api/v1/bookings/reservations\"";
    private static final String END_USE_REQUESTS = "method=\"PATCH\", uri=\"/api/v1/bookings/{id}\"";
    private static final String LOG_IN_REQUESTS = "method=\"POST\", uri=\"/api/v1/sessions\"";
    private static final String AVAILABLE_SCOOTERS_REQUESTS = "method=\"GET\", uri=\"/api/v1/scooters\"";
    private static final String MY_SHIFT_REQUESTS = "method=\"GET\", uri=\"/api/v1/couriers/me/shift\"";

    private static String p95Latency(String requests) {
        return "histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{" + requests + "}"
                + WINDOW + ")))";
    }

    /**
     * The share of these requests answered with 5xx. With requests and no 5xx there is no series of
     * errors: "or vector(0)" makes it 0 %. Unlike the alerts, one error is enough to show it: the page
     * shows the share as it is, the alerts wait for a second error so as not to wake anyone for one.
     */
    private static String serverErrors(String requests) {
        return "(sum(rate(http_server_requests_seconds_count{" + requests + ", status=~\"5..\"}" + WINDOW
                + ")) or vector(0)) / sum(rate(http_server_requests_seconds_count{" + requests + "}" + WINDOW + "))";
    }

    /** As {@link #serverErrors}, over both parts of the requests of the API. */
    private static String apiServerErrors() {
        return "(sum(" + apiRequests(", status=~\"5..\"") + ") or vector(0)) / sum(" + apiRequests("") + ")";
    }

    private static String apiRequests(String status) {
        return "rate(http_server_requests_seconds_count{" + API_REQUESTS + status + "}" + WINDOW
                + ") or rate(http_server_requests_seconds_count{" + THIS_PAGE_ANSWERED + status + "}" + WINDOW + ")";
    }

    /** The answer of {@code /api/v1/query}. */
    record QueryResponse(String status, Data data, String error) {}

    record Data(String resultType, List<Sample> result) {}

    /** A series of an instant vector: its labels and its value, {@code [<time>, "<value>"]}. */
    record Sample(Map<String, String> metric, List<Object> value) {}
}
