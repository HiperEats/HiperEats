package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import pt.ua.hipereats.adapters.out.identity.KeycloakProperties;

/** Which Keycloak tokens the backend accepts, once their signature is checked (HE-195). */
class TokenValidatorTest {

    private static final KeycloakProperties KEYCLOAK =
            new KeycloakProperties(URI.create("http://keycloak:8080"), "hipereats", "hipereats-backend", null);
    private static final String ISSUER = "http://keycloak:8080/realms/hipereats";

    private final OAuth2TokenValidator<Jwt> validator = SecurityConfiguration.tokenValidator(KEYCLOAK, List.of());

    private static Jwt.Builder tokenOfSofia() {
        Instant now = Instant.now();
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuer(ISSUER)
                .claim("azp", "hipereats-backend")
                .claim("email", "sofia@example.test")
                .claim("email_verified", true)
                .issuedAt(now.minusSeconds(60))
                .expiresAt(now.plusSeconds(600));
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenIsFromTheRealmForTheBackendAndNotExpired_thenItIsValid() {
        assertThat(validator.validate(tokenOfSofia().build()).hasErrors()).isFalse();
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenHasExpired_thenItIsRefused() {
        Instant now = Instant.now();
        Jwt expired = tokenOfSofia()
                .issuedAt(now.minusSeconds(3600))
                .expiresAt(now.minusSeconds(600))
                .build();

        assertThat(validator.validate(expired).hasErrors()).isTrue();
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenIsFromAnotherRealm_thenItIsRefused() {
        Jwt otherRealm =
                tokenOfSofia().issuer("http://keycloak:8080/realms/master").build();

        assertThat(validator.validate(otherRealm).hasErrors()).isTrue();
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenWasIssuedToAnotherClient_thenItIsRefused() {
        Jwt otherClient = tokenOfSofia().claim("azp", "account-console").build();

        assertThat(validator.validate(otherClient).hasErrors()).isTrue();
    }

    /** The email is how the platform finds the account, so Keycloak must have verified it. */
    @Test
    @Requirement("HE-28")
    void whenTheEmailIsNotVerified_thenItIsRefused() {
        Jwt notVerified = tokenOfSofia().claim("email_verified", false).build();

        assertThat(validator.validate(notVerified).hasErrors()).isTrue();
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenDoesNotSayWhetherTheEmailIsVerified_thenItIsRefused() {
        Jwt unknown =
                tokenOfSofia().claims(claims -> claims.remove("email_verified")).build();

        assertThat(validator.validate(unknown).hasErrors()).isTrue();
    }

    @Test
    @Requirement("HE-36")
    void whenAnotherValidatorRefusesTheToken_thenItIsRefused() {
        OAuth2TokenValidator<Jwt> refusesAll =
                token -> OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        OAuth2TokenValidator<Jwt> withAccountCheck =
                SecurityConfiguration.tokenValidator(KEYCLOAK, List.of(refusesAll));

        assertThat(withAccountCheck.validate(tokenOfSofia().build()).hasErrors())
                .isTrue();
    }
}
