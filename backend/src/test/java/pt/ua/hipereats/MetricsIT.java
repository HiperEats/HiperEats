package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.test.web.servlet.client.RestTestClient;

/** What Prometheus reads from the backend (HE-478): the metrics behind the dashboard and the alerts on the SLOs. */
@IntegrationTest
class MetricsIT {

    private static final String PROMETHEUS = "/actuator/prometheus";

    @Autowired
    private RestTestClient client;

    /** Docker Compose does not publish this port, so only its other containers reach it. */
    @LocalManagementPort
    private int managementPort;

    @Test
    void whenPrometheusReadsTheMetricsWithoutAToken_thenItGetsThem() {
        onTheManagementPort().get().uri(PROMETHEUS).exchange().expectStatus().isOk();
    }

    @Test
    void whenTheMetricsAreRequestedOnThePortOfTheApi_thenTheyAreNotThere() {
        client.get().uri(PROMETHEUS).exchange().expectStatus().isNotFound();
    }

    /** The limits of SLO1 and SLO7 (500 ms), and of SLO4 and SLO6 (1 s), without interpolation between buckets. */
    @ParameterizedTest
    @ValueSource(strings = {"0.5", "1.0"})
    void whenARequestWasAnswered_thenItsDurationIsCountedInABucketAtEachSloLimit(String limitInSeconds) {
        client.get().uri("/api/status").exchange().expectStatus().isOk();

        assertThat(metrics().lines())
                .anyMatch(line -> line.startsWith("http_server_requests_seconds_bucket{")
                        && line.contains("uri=\"/api/status\"")
                        && line.contains("le=\"" + limitInSeconds + "\""));
    }

    /** Prometheus estimates the p95 between two buckets, so with only a few the dashboard would be wrong. */
    @Test
    void whenARequestWasAnswered_thenItsDurationHasAFullHistogram() {
        client.get().uri("/api/status").exchange().expectStatus().isOk();

        assertThat(metrics()
                        .lines()
                        .filter(line -> line.startsWith("http_server_requests_seconds_bucket{")
                                && line.contains("uri=\"/api/status\"")))
                .hasSizeGreaterThan(20);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator", "/actuator/metrics", "/actuator/env"})
    void whenAnotherActuatorEndpointIsRequestedWithoutAToken_thenItIsRefused(String uri) {
        client.get().uri(uri).exchange().expectStatus().isUnauthorized();
        onTheManagementPort().get().uri(uri).exchange().expectStatus().isUnauthorized();
    }

    private RestTestClient onTheManagementPort() {
        return RestTestClient.bindToServer()
                .baseUrl("http://localhost:" + managementPort)
                .build();
    }

    private String metrics() {
        String body = onTheManagementPort()
                .get()
                .uri(PROMETHEUS)
                .exchange()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
        return body == null ? "" : body;
    }
}
