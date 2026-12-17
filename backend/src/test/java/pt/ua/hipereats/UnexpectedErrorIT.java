package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.domain.account.Role;

/** An unexpected error in the running application (HE-1427): what the caller gets and what Grafana counts. */
@IntegrationTest
class UnexpectedErrorIT {

    private static final String URL = "/api/v1/reports/performance";

    @Autowired
    private RestTestClient client;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private FakePlatformMetrics platformMetrics;

    @LocalManagementPort
    private int managementPort;

    private String managerToken;

    @BeforeEach
    void breakAPageOfTheManager() {
        testAccounts.deleteAll();
        managerToken = testAccounts.tokenOf(testAccounts.create("marta@example.test", Role.CHAIN_MANAGER));
        platformMetrics.breakUnexpectedly();
    }

    @AfterEach
    void repairIt() {
        platformMetrics.reset();
    }

    @Test
    void whenARequestFailsUnexpectedly_thenTheAnswerHasTheIdOfTheRequestAndNotTheCause() {
        EntityExchangeResult<String> answer = failingRequest();

        assertThat(answer.getResponseHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        String id = answer.getResponseHeaders().getFirst("X-Request-Id");
        assertThat(id).isNotBlank();
        assertThat(answer.getResponseBody())
                .contains("\"requestId\":\"" + id + "\"")
                .doesNotContain("broken");
    }

    /** The error rate of the dashboard and its alerts read this count. */
    @Test
    void whenARequestFailsUnexpectedly_thenTheMetricsCountA500OfItsEndpoint() {
        failingRequest();

        String metrics = RestTestClient.bindToServer()
                .baseUrl("http://localhost:" + managementPort)
                .build()
                .get()
                .uri("/actuator/prometheus")
                .exchange()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
        assertThat(metrics.lines())
                .anyMatch(line -> line.startsWith("http_server_requests_seconds_count{")
                        && line.contains("status=\"500\"")
                        && line.contains("uri=\"" + URL + "\""));
    }

    private EntityExchangeResult<String> failingRequest() {
        return client.get()
                .uri(URL)
                .header("Authorization", "Bearer " + managerToken)
                .exchange()
                .expectStatus()
                .isEqualTo(500)
                .expectBody(String.class)
                .returnResult();
    }
}
