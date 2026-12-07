package pt.ua.hipereats;

import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.adapters.out.identity.KeycloakProperties;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * Logging in and the access tokens, with the real Keycloak (HE-195): Keycloak checks the password
 * and signs the tokens; the platform decides the role and whether the account may still get in.
 */
@IntegrationTest
class AuthenticationIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private IdentityProvider identityProvider;

    @Autowired
    private KeycloakProperties keycloak;

    private UserAccount sofia;

    /** Sofia is an active admin, with the default password. */
    @BeforeEach
    void createSofia() {
        testAccounts.deleteAll();
        sofia = testAccounts.create("sofia@example.test", Role.ADMIN);
    }

    private RestTestClient.ResponseSpec logIn(String email, String password) {
        return client.post()
                .uri("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password))
                .exchange();
    }

    private RestTestClient.ResponseSpec listUsersWith(String token) {
        return client.get()
                .uri("/api/v1/users")
                .header("Authorization", "Bearer " + token)
                .exchange();
    }

    @Test
    @Requirement("HE-28")
    void whenThePasswordIsRight_thenKeycloakTokenAndTheRoleOfThePlatformAreReturned() {
        logIn("Sofia@Example.test", TestAccounts.PASSWORD)
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.email")
                .isEqualTo("sofia@example.test")
                .jsonPath("$.role")
                .isEqualTo("ADMIN")
                .jsonPath("$.tokenType")
                .isEqualTo("Bearer")
                .jsonPath("$.accessToken")
                .isNotEmpty()
                .jsonPath("$.expiresAt")
                .isNotEmpty();
    }

    @Test
    @Requirement("HE-28")
    void whenThePasswordIsWrongOrTheEmailUnknown_thenTheSame401IsAnswered() {
        logIn("sofia@example.test", "wrong-password")
                .expectStatus()
                .isUnauthorized()
                .expectBody()
                .jsonPath("$.detail")
                .isEqualTo("Wrong email or password")
                .jsonPath("$.accessToken")
                .doesNotExist();
        logIn("nobody@example.test", "wrong-password")
                .expectStatus()
                .isUnauthorized()
                .expectBody()
                .jsonPath("$.detail")
                .isEqualTo("Wrong email or password");
    }

    @Test
    @Requirement("HE-28")
    void whenKeycloakKnowsThePersonButThePlatformHasNoAccount_thenLogInIsRefused() {
        identityProvider.register("stranger@example.test", TestAccounts.PASSWORD);

        logIn("stranger@example.test", TestAccounts.PASSWORD)
                .expectStatus()
                .isUnauthorized()
                .expectBody()
                .jsonPath("$.detail")
                .isEqualTo("Wrong email or password");
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenIsValidButItsEmailHasNoAccount_thenItIsRefused() {
        identityProvider.register("stranger@example.test", TestAccounts.PASSWORD);
        String token = testAccounts.tokenOf("stranger@example.test", TestAccounts.PASSWORD);

        listUsersWith(token).expectStatus().isUnauthorized();
    }

    @Test
    @Requirement("HE-28")
    void whenNoTokenIsSent_thenTheApiAnswers401WithAProblemDetail() {
        client.get()
                .uri("/api/v1/users")
                .exchange()
                .expectStatus()
                .isUnauthorized()
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo(401);
    }

    /** Same claims as a real token of Sofia, but signed by a key that is not the realm's. */
    @Test
    @Requirement("HE-28")
    void whenTheTokenIsNotSignedByTheRealm_thenItIsRefused() throws JOSEException {
        RSAKey forgerKey = new RSAKeyGenerator(2048).keyID("forger").generate();
        NimbusJwtEncoder forger = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(forgerKey)));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(keycloak.issuer())
                .subject("forged")
                .claim("azp", keycloak.clientId())
                .claim("email", "sofia@example.test")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .build();
        String forged = forger.encode(JwtEncoderParameters.from(
                        JwsHeader.with(SignatureAlgorithm.RS256).keyId("forger").build(), claims))
                .getTokenValue();

        listUsersWith(forged).expectStatus().isUnauthorized();
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenIsValid_thenTheRoleOfThePlatformIsChecked() {
        listUsersWith(testAccounts.tokenOf(sofia)).expectStatus().isOk();

        UserAccount rita = testAccounts.create("rita@example.test", Role.COURIER);
        listUsersWith(testAccounts.tokenOf(rita)).expectStatus().isForbidden();
    }

    @Test
    @Requirement("HE-36")
    void whenTheAccountWasDeactivatedAfterLoggingIn_thenItsTokenIsRefused() {
        String token = testAccounts.tokenOf(sofia);
        accounts.save(sofia.deactivate(Instant.now()));

        listUsersWith(token).expectStatus().isUnauthorized();
    }

    @Test
    @Requirement("HE-36")
    void whenTheAccountIsDeactivated_thenTheRightPasswordGetsTheDeactivatedMessage() {
        accounts.save(sofia.deactivate(Instant.now()));

        logIn("sofia@example.test", TestAccounts.PASSWORD)
                .expectStatus()
                .isUnauthorized()
                .expectBody()
                .jsonPath("$.detail")
                .isEqualTo("This account has been deactivated");
        logIn("sofia@example.test", "wrong-password")
                .expectStatus()
                .isUnauthorized()
                .expectBody()
                .jsonPath("$.detail")
                .isEqualTo("Wrong email or password");
    }

    @Test
    @Requirement("HE-36")
    void whenTheAccountIsActivatedAgain_thenTheTokenFromBeforeTheDeactivationStaysRefused() {
        String oldToken = testAccounts.tokenOf(sofia);
        accounts.save(sofia.deactivate(Instant.now()).activate());

        // A token states its issue time in whole seconds, so one from the same second as the
        // deactivation is still refused: log in again until a token from a later second is accepted.
        await().atMost(Duration.ofSeconds(5))
                .pollInterval(Duration.ofMillis(250))
                .untilAsserted(() -> {
                    String newToken = logIn("sofia@example.test", TestAccounts.PASSWORD)
                            .expectStatus()
                            .isOk()
                            .returnResult(SessionBody.class)
                            .getResponseBody()
                            .accessToken();
                    listUsersWith(newToken).expectStatus().isOk();
                });

        listUsersWith(oldToken).expectStatus().isUnauthorized();
    }

    record SessionBody(String accessToken) {}

    @Test
    void whenPublicEndpointsAreCalledWithoutToken_thenTheyAnswer() {
        client.get().uri("/api/status").exchange().expectStatus().isOk();
        client.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }
}
