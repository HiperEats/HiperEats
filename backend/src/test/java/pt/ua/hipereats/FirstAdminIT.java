package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.in.FirstAdminUseCase;
import pt.ua.hipereats.domain.account.Role;

/**
 * The first admin of a new installation (HE-35), with the real database and Keycloak. At start-up
 * the backend runs the same use case with FIRST_ADMIN_EMAIL and FIRST_ADMIN_PASSWORD (not set in
 * the tests, see FirstAdminInitializerTest).
 */
@IntegrationTest
class FirstAdminIT {

    @Autowired
    private FirstAdminUseCase firstAdmin;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private RestTestClient client;

    @BeforeEach
    void emptyPlatform() {
        testAccounts.deleteAll();
    }

    @Test
    @Requirement("HE-35")
    void whenThePlatformHasNoAdmin_thenTheFirstAdminIsCreatedAndCanLogIn() {
        assertThat(firstAdmin.createFirstAdminIfNone("first-admin@example.test", "First-admin-1"))
                .isTrue();

        client.post()
                .uri("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "first-admin@example.test", "password", "First-admin-1"))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.role")
                .isEqualTo("ADMIN");
    }

    @Test
    @Requirement("HE-35")
    void whenThePlatformAlreadyHasAnAdmin_thenNoOtherIsCreated() {
        testAccounts.create("sofia@example.test", Role.ADMIN);

        assertThat(firstAdmin.createFirstAdminIfNone("first-admin@example.test", "First-admin-1"))
                .isFalse();
    }
}
