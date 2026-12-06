package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Arrays;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.domain.account.Role;

/**
 * Creating accounts through the API with the real Keycloak (HE-35): the account on the platform and
 * its identity in Keycloak are created together, or neither is.
 */
@IntegrationTest
class AccountCreationIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private DataSource dataSource;

    private String sofiaToken;
    private long aveiro;

    @BeforeEach
    void createSofiaAndAStore() {
        testAccounts.deleteAll();
        sofiaToken = testAccounts.tokenOf(testAccounts.create("sofia@example.test", Role.ADMIN));
        aveiro = new FleetTestData(dataSource).createStore("Aveiro", 20);
    }

    private RestTestClient.ResponseSpec create(String email, String password, String token) {
        RestTestClient.RequestBodySpec request =
                client.post().uri("/api/v1/users").contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return request.body(Map.of(
                        "email",
                        email,
                        "name",
                        "Rita Silva",
                        "role",
                        "COURIER",
                        "storeId",
                        aveiro,
                        "password",
                        password))
                .exchange();
    }

    private String[] emailsOnThePlatform() {
        return Arrays.stream(client.get()
                        .uri("/api/v1/users")
                        .header("Authorization", "Bearer " + sofiaToken)
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .returnResult(UserBody[].class)
                        .getResponseBody())
                .map(UserBody::email)
                .toArray(String[]::new);
    }

    @Test
    @Requirement("HE-35")
    void whenAnAdminCreatesAnAccount_thenItIsCreatedWithItsLocationAndCanLogIn() {
        UserBody rita = create("rita@example.test", "Secret-123", sofiaToken)
                .expectStatus()
                .isCreated()
                .expectHeader()
                .value("Location", location -> assertThat(location).matches(".*/api/v1/users/\\d+"))
                .returnResult(UserBody.class)
                .getResponseBody();

        assertThat(rita.email()).isEqualTo("rita@example.test");
        assertThat(rita.storeId()).isEqualTo(aveiro);
        client.post()
                .uri("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "rita@example.test", "password", "Secret-123"))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.role")
                .isEqualTo("COURIER");
    }

    /**
     * Keycloak refuses the identity after the account was saved, so the account must be rolled back.
     * Keycloak being down takes the same path (an exception from the identity provider): its 503 is
     * tested in UserControllerTest and AccountServiceTest.
     */
    @Test
    @Requirement("HE-35")
    void whenKeycloakRefusesTheIdentity_thenNoAccountIsLeftOnThePlatform() {
        create("rita@example.test", "Short-1", sofiaToken).expectStatus().isBadRequest();

        assertThat(emailsOnThePlatform()).containsExactly("sofia@example.test");
    }

    @Test
    @Requirement("HE-35")
    void whenNoTokenIsSent_thenCreatingAnAccountIsUnauthorized() {
        create("rita@example.test", "Secret-123", null).expectStatus().isUnauthorized();

        assertThat(emailsOnThePlatform()).containsExactly("sofia@example.test");
    }

    record UserBody(long id, String email, Long storeId) {}
}
