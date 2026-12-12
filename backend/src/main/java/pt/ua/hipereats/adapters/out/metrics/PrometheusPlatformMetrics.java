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
 * <p>Prometheus runs only in production ({@code docker-compose.prod.yml} sets {@code PROMETHEUS_URL}).
 * Elsewhere the URL is empty and the metrics are unavailable at once, without asking any host.
 */
@Component
public class PrometheusPlatformMetrics implements PlatformMetricsSource {

    /** The longest the page waits for all the queries together. */
    static final Duration DEADLINE = Duration.ofSeconds(5);

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);

    private static final String WINDOW = "[" + WINDOW_MINUTES + "m]";

    /**
     * The requests of the API: not those for the metrics and the health, nor those of this page, which
     * answers 503 itself while Prometheus is down (as in the alert ApiServerErrors).
     */
    private static final String API_REQUESTS = "uri!~\"/actuator.*|/healthz|/api/v1/reports/performance\"";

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
                for (Map.Entry<PlatformSlo, Future<OptionalDouble>> entry : pending.entrySet()) {
                    long left = Math.max(0, deadlineNanos - System.nanoTime());
                    values.put(entry.getKey(), entry.getValue().get(left, TimeUnit.NANOSECONDS));
                }
                return values;
            } finally {
                // Interrupts the queries still running, so close() does not wait for their answers.
                queries.shutdownNow();
            }
        } catch (ExecutionException e) {
            if (e.getCause() instanceof PlatformMetricsUnavailableException unavailable) {
                throw unavailable;
            }
            throw new PlatformMetricsUnavailableException("Prometheus could not be read", e.getCause());
        } catch (TimeoutException e) {
            throw new PlatformMetricsUnavailableException("Prometheus did not answer within " + timeLimit, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlatformMetricsUnavailableException("Interrupted while reading Prometheus", e);
        }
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
            case REPORTS -> p95Latency("method=\"GET\", uri=~\"/api/v1/reports/.*\"");
            case START_USE_ERRORS -> serverErrors(START_USE_REQUESTS);
            case RESERVE_ERRORS -> serverErrors(RESERVE_REQUESTS);
            case END_USE_ERRORS -> serverErrors(END_USE_REQUESTS);
            case LOG_IN_ERRORS -> serverErrors(LOG_IN_REQUESTS);
            case AVAILABLE_SCOOTERS_ERRORS -> serverErrors(AVAILABLE_SCOOTERS_REQUESTS);
            case MY_SHIFT_ERRORS -> serverErrors(MY_SHIFT_REQUESTS);
            case API_SERVER_ERRORS -> serverErrors(API_REQUESTS);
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

    /** The answer of {@code /api/v1/query}. */
    record QueryResponse(String status, Data data, String error) {}

    record Data(String resultType, List<Sample> result) {}

    /** A series of an instant vector: its labels and its value, {@code [<time>, "<value>"]}. */
    record Sample(Map<String, String> metric, List<Object> value) {}
}
