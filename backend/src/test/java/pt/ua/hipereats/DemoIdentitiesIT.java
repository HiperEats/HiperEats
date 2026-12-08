package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.in.DemoIdentitiesUseCase;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * The identities of the demo accounts (HE-477), with the real database and Keycloak. At start-up the
 * backend runs the same use case with DEMO_PASSWORD (not set in the tests, see
 * DemoIdentitiesInitializerTest).
 */
@IntegrationTest
class DemoIdentitiesIT {

    private static final String DOMAIN = "demo.hipereats.test";
    private static final String PASSWORD = "Demo-pass-1";

    @Autowired
    private DemoIdentitiesUseCase demoIdentities;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private RestTestClient client;

    @BeforeEach
    void emptyPlatform() {
        testAccounts.deleteAll();
    }

    /** What the demo data does: an account on the platform, without its identity in Keycloak. */
    private void demoDataAccount(String email, Role role) {
        accounts.save(UserAccount.newAccount(email, "Demo account", role, null));
    }

    private RestTestClient.ResponseSpec logIn(String email, String password) {
        return client.post()
                .uri("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password))
                .exchange();
    }

    @Test
    @Requirement("HE-477")
    void whenTheDemoIdentitiesAreCreated_thenADemoAccountCanLogInWithTheDemoPassword() {
        demoDataAccount("operator@demo.hipereats.test", Role.OPERATOR);

        demoIdentities.registerDemoIdentities(DOMAIN, PASSWORD);

        logIn("operator@demo.hipereats.test", PASSWORD)
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.role")
                .isEqualTo("OPERATOR");
    }

    @Test
    @Requirement("HE-477")
    void whenTheBackendStartsAgain_thenNoIdentityIsCreatedTwiceAndTheDemoAccountStillLogsIn() {
        demoDataAccount("manager@demo.hipereats.test", Role.CHAIN_MANAGER);
        demoIdentities.registerDemoIdentities(DOMAIN, PASSWORD);

        int createdAgain = demoIdentities.registerDemoIdentities(DOMAIN, PASSWORD);

        assertThat(createdAgain).isZero();
        logIn("manager@demo.hipereats.test", PASSWORD).expectStatus().isOk();
    }

    @Test
    @Requirement("HE-477")
    void whenAnAccountIsNotADemoAccount_thenItGetsNoIdentity() {
        demoDataAccount("someone@example.test", Role.OPERATOR);

        demoIdentities.registerDemoIdentities(DOMAIN, PASSWORD);

        logIn("someone@example.test", PASSWORD).expectStatus().isUnauthorized();
    }
}
