package pt.ua.hipereats.adapters.out.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.metrics.PlatformSlo;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * The queries of {@link PrometheusPlatformMetrics} against a real Prometheus (HE-485), of the same
 * image as {@code docker-compose.prod.yml}, that reads the metrics of the backend under test every
 * second: so the queries are valid PromQL and use the names of the metrics the backend really
 * exports (HE-478).
 */
@IntegrationTest
class PrometheusPlatformMetricsIT {

    private static GenericContainer<?> prometheus;

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private RestTestClient client;

    @Autowired
    private RecordTelemetryUseCase recordTelemetry;

    @Autowired
    private Clock clock;

    @BeforeEach
    void startPrometheusReadingTheBackend() {
        if (prometheus != null) {
            return;
        }
        Testcontainers.exposeHostPorts(managementPort);
        String configuration = """
                global:
                  scrape_interval: 1s
                scrape_configs:
                  - job_name: hipereats-backend
                    metrics_path: /actuator/prometheus
                    static_configs:
                      - targets: ["host.testcontainers.internal:%d"]
                """.formatted(managementPort);
        prometheus = new GenericContainer<>("prom/prometheus:v3.16.0")
                .withCopyToContainer(Transferable.of(configuration), "/etc/prometheus/prometheus.yml")
                .withExposedPorts(9090)
                .waitingFor(Wait.forHttp("/-/ready").forPort(9090));
        prometheus.start();
    }

    @AfterAll
    static void stopPrometheus() {
        if (prometheus != null) {
            prometheus.stop();
            prometheus = null;
        }
    }

    private PrometheusPlatformMetrics metrics() {
        return new PrometheusPlatformMetrics(
                "http://" + prometheus.getHost() + ":" + prometheus.getMappedPort(9090), Duration.ofSeconds(5));
    }

    @Test
    @Requirement("HE-485")
    void whenEverySloIsQueried_thenPrometheusAcceptsEveryQuery() {
        PrometheusPlatformMetrics metrics = metrics();

        assertThatNoException()
                .isThrownBy(() -> assertThat(metrics.current(List.of(PlatformSlo.values())))
                        .containsOnlyKeys(PlatformSlo.values()));
    }

    /**
     * Wrong passwords: a refused log-in (401) is a correct answer, so it counts in the latency of
     * logging in and in its errors as 0 %, and in the errors of the whole API.
     */
    @Test
    @Requirement("HE-485")
    void whenUsersLogInWhilePrometheusReadsTheBackend_thenLoggingInHasALatencyAndNoServerErrors() {
        PrometheusPlatformMetrics metrics = metrics();

        await().atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    client.post()
                            .uri("/api/v1/sessions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body("{\"email\": \"nobody@example.test\", \"password\": \"Wrong-123\"}")
                            .exchange()
                            .expectStatus()
                            .isUnauthorized();

                    Map<PlatformSlo, OptionalDouble> values = metrics.current(
                            List.of(PlatformSlo.LOG_IN, PlatformSlo.LOG_IN_ERRORS, PlatformSlo.API_SERVER_ERRORS));
                    assertThat(values.get(PlatformSlo.LOG_IN)).isPresent();
                    assertThat(values.get(PlatformSlo.LOG_IN).getAsDouble()).isPositive();
                    assertThat(values.get(PlatformSlo.LOG_IN_ERRORS)).hasValue(0.0);
                    assertThat(values.get(PlatformSlo.API_SERVER_ERRORS)).isPresent();
                });
    }

    /** SLO2: the lag of the readings the backend records, as the timer of HE-478 measures it. */
    @Test
    @Requirement("HE-485")
    void whenReadingsAreRecordedWhilePrometheusReadsTheBackend_thenTheTelemetryLagHasAValue() {
        PrometheusPlatformMetrics metrics = metrics();

        await().atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    recordTelemetry.record(new TelemetryReading(
                            "PROM-" + UUID.randomUUID().toString().substring(0, 8),
                            OffsetDateTime.now(clock).minusSeconds(2),
                            80,
                            40.6405,
                            -8.6538,
                            true,
                            null));

                    OptionalDouble lag =
                            metrics.current(List.of(PlatformSlo.TELEMETRY_LAG)).get(PlatformSlo.TELEMETRY_LAG);
                    assertThat(lag).isPresent();
                    assertThat(lag.getAsDouble()).isPositive();
                });
    }
}
