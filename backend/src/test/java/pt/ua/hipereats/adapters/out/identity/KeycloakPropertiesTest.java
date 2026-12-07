package pt.ua.hipereats.adapters.out.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.net.URI;
import org.junit.jupiter.api.Test;

class KeycloakPropertiesTest {

    private static final String SECRET = "a-random-secret-of-at-least-32-characters";

    private static KeycloakProperties properties(String url, String secret) {
        return new KeycloakProperties(URI.create(url), "hipereats", "hipereats-backend", secret);
    }

    @Test
    @Requirement("HE-28")
    void whenTheUrlIsGiven_thenTheAddressesOfTheRealmAreBuiltFromIt() {
        KeycloakProperties keycloak = properties("http://keycloak:8080/", SECRET);

        assertThat(keycloak.issuer()).isEqualTo("http://keycloak:8080/realms/hipereats");
        assertThat(keycloak.jwkSetUri())
                .isEqualTo("http://keycloak:8080/realms/hipereats/protocol/openid-connect/certs");
        assertThat(keycloak.tokenUri())
                .isEqualTo("http://keycloak:8080/realms/hipereats/protocol/openid-connect/token");
        assertThat(keycloak.usersUri()).isEqualTo("http://keycloak:8080/admin/realms/hipereats/users");
    }

    @Test
    @Requirement("HE-28")
    void whenTheClientSecretIsMissingOrShort_thenItIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> properties("http://keycloak:8080", null).requireClientSecret());
        assertThatIllegalArgumentException()
                .isThrownBy(
                        () -> properties("http://keycloak:8080", "change-me").requireClientSecret());
        assertThatIllegalArgumentException()
                .isThrownBy(() -> properties(
                                "http://keycloak:8080", "x".repeat(KeycloakProperties.MIN_SECRET_LENGTH - 1))
                        .requireClientSecret());
    }

    @Test
    @Requirement("HE-28")
    void whenTheClientSecretIsLongEnough_thenItIsAccepted() {
        assertThatNoException()
                .isThrownBy(() -> properties("http://keycloak:8080", "x".repeat(KeycloakProperties.MIN_SECRET_LENGTH))
                        .requireClientSecret());
    }

    @Test
    @Requirement("HE-28")
    void whenTheRealmOrClientIsMissing_thenThePropertiesAreRefused() {
        URI url = URI.create("http://keycloak:8080");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new KeycloakProperties(url, " ", "hipereats-backend", SECRET));
        assertThatIllegalArgumentException().isThrownBy(() -> new KeycloakProperties(url, "hipereats", null, SECRET));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new KeycloakProperties(null, "hipereats", "hipereats-backend", SECRET));
    }
}
