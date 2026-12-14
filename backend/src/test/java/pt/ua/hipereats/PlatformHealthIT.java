package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.domain.account.Role;

/**
 * The health page of the admin through the API with the real Keycloak (HE-486): the admin sees the
 * components and the accounts of each role; the other roles and the anonymous callers do not.
 */
@IntegrationTest
class PlatformHealthIT {

    private static final String URL = "/api/v1/admin/platform-health";

    @Autowired
    private RestTestClient client;

    @Autowired
    private TestAccounts testAccounts;

    private String adminToken;

    @BeforeEach
    void createAnAdmin() {
        testAccounts.deleteAll();
        adminToken = testAccounts.tokenOf(testAccounts.create("sofia@example.test", Role.ADMIN));
    }

    @Test
    @Requirement("HE-486")
    void whenAnAdminAsks_thenTheComponentsAndTheAccountsOfEachRoleAreReturned() {
        HealthBody health = client.get()
                .uri(URL)
                .header("Authorization", "Bearer " + adminToken)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(HealthBody.class)
                .getResponseBody();

        assertThat(health.components())
                .extracting(HealthBody.Component::name)
                .containsExactly("backend", "database", "mqtt-broker", "simulator");
        assertThat(health.components().get(0).up()).isTrue();
        assertThat(health.components().get(1).up()).isTrue();
        assertThat(health.accountsByRole())
                .containsEntry("ADMIN", 1L)
                .containsEntry("COURIER", 0L)
                .hasSize(Role.values().length);
    }

    /**
     * The integration tests do not connect to a broker (telemetry is off), so the broker and the
     * simulator are down here: the page must say so, not report them up.
     */
    @Test
    @Requirement("HE-486")
    void whenTelemetryIsOff_thenTheBrokerAndTheSimulatorAreReportedDown() {
        HealthBody health = client.get()
                .uri(URL)
                .header("Authorization", "Bearer " + adminToken)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(HealthBody.class)
                .getResponseBody();

        assertThat(isUp(health, "mqtt-broker")).isFalse();
        assertThat(isUp(health, "simulator")).isFalse();
    }

    @Test
    @Requirement("HE-486")
    void whenAnOperatorAsks_thenItIsForbidden() {
        String operatorToken = testAccounts.tokenOf(testAccounts.create("olga@example.test", Role.OPERATOR));

        client.get()
                .uri(URL)
                .header("Authorization", "Bearer " + operatorToken)
                .exchange()
                .expectStatus()
                .isForbidden();
    }

    @Test
    @Requirement("HE-486")
    void whenNoTokenIsSent_thenItIsUnauthorized() {
        client.get().uri(URL).exchange().expectStatus().isUnauthorized();
    }

    private static boolean isUp(HealthBody health, String name) {
        return health.components().stream()
                .filter(component -> component.name().equals(name))
                .findFirst()
                .orElseThrow()
                .up();
    }

    /** The body of the health page, as the API sends it. */
    record HealthBody(List<Component> components, Map<String, Long> accountsByRole) {

        record Component(String name, boolean up) {}
    }
}
