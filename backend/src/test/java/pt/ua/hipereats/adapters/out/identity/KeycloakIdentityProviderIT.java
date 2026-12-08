package pt.ua.hipereats.adapters.out.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.IdentityProviderUnavailableException;
import pt.ua.hipereats.application.InvalidCredentialsException;
import pt.ua.hipereats.application.PasswordRejectedException;
import pt.ua.hipereats.application.port.out.IssuedToken;
import pt.ua.hipereats.domain.account.InvalidAccountException;

/** The Keycloak adapter against the real Keycloak of the tests, with the realm of the repository (HE-195). */
@IntegrationTest
class KeycloakIdentityProviderIT {

    @Autowired
    private KeycloakIdentityProvider keycloak;

    @Autowired
    private KeycloakProperties properties;

    @Autowired
    private TestAccounts testAccounts;

    @BeforeEach
    void deleteTheUsers() {
        testAccounts.deleteAll();
    }

    @Test
    @Requirement("HE-28")
    void whenTheIdentityIsRegistered_thenItLogsInWithItsPasswordAndGetsAnEightHourToken() {
        keycloak.register("rita@example.test", "Secret-123");

        Instant before = Instant.now();
        IssuedToken token = keycloak.authenticate("rita@example.test", "Secret-123");

        assertThat(token.value()).isNotBlank();
        assertThat(token.expiresAt())
                .isBetween(
                        before.plus(Duration.ofHours(8)).minusSeconds(5),
                        Instant.now().plus(Duration.ofHours(8)).plusSeconds(5));
    }

    @Test
    @Requirement("HE-28")
    void whenThePasswordIsWrongOrTheEmailUnknown_thenTheCredentialsAreInvalid() {
        keycloak.register("rita@example.test", "Secret-123");

        assertThatThrownBy(() -> keycloak.authenticate("rita@example.test", "wrong-password"))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> keycloak.authenticate("nobody@example.test", "Secret-123"))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> keycloak.authenticate("rita@example.test", ""))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @Requirement("HE-35")
    void whenTheEmailIsAlreadyRegistered_thenRegisteringItAgainIsRefused() {
        keycloak.register("rita@example.test", "Secret-123");

        assertThatThrownBy(() -> keycloak.register("rita@example.test", "Other-456"))
                .isInstanceOf(EmailAlreadyUsedException.class);
    }

    /** The password policy of the realm (assumption, HE-35): at least 8 characters, and not the email. */
    @Test
    @Requirement("HE-35")
    void whenThePasswordHasSevenCharacters_thenItIsRejectedAndTheIdentityIsNotCreated() {
        assertThatThrownBy(() -> keycloak.register("rita@example.test", "Short-1"))
                .isInstanceOf(PasswordRejectedException.class);

        // Nothing was created, so the same email can still be registered.
        assertThatNoException().isThrownBy(() -> keycloak.register("rita@example.test", "Secret-123"));
    }

    @Test
    @Requirement("HE-35")
    void whenThePasswordHasEightCharacters_thenTheIdentityIsCreated() {
        keycloak.register("rita@example.test", "Short-12");

        assertThat(keycloak.authenticate("rita@example.test", "Short-12").value())
                .isNotBlank();
    }

    @Test
    @Requirement("HE-35")
    void whenThePasswordIsTheEmail_thenItIsRejected() {
        assertThatThrownBy(() -> keycloak.register("tiago@example.test", "tiago@example.test"))
                .isInstanceOf(PasswordRejectedException.class);
    }

    /** An email the backend's own check lets through, but Keycloak's user profile refuses. */
    @Test
    @Requirement("HE-35")
    void whenKeycloakRefusesTheEmail_thenTheAccountIsInvalidAndNotUnavailable() {
        assertThatThrownBy(() -> keycloak.register("ri<ta>@example.test", "Secret-123"))
                .isInstanceOf(InvalidAccountException.class);
    }

    @Test
    @Requirement("HE-35")
    void whenAnIdentityIsRemoved_thenItCanNoLongerLogInAndItsEmailCanBeRegisteredAgain() {
        keycloak.register("rita@example.test", "Secret-123");

        keycloak.remove("rita@example.test");

        assertThatThrownBy(() -> keycloak.authenticate("rita@example.test", "Secret-123"))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThatNoException().isThrownBy(() -> keycloak.register("rita@example.test", "Other-456"));
    }

    @Test
    @Requirement("HE-35")
    void whenTheIdentityToRemoveDoesNotExist_thenNothingHappens() {
        assertThatNoException().isThrownBy(() -> keycloak.remove("nobody@example.test"));
    }

    @Test
    @Requirement("HE-28")
    void whenKeycloakCannotBeReached_thenItIsUnavailableAndNotAWrongPassword() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        KeycloakIdentityProvider unreachable = new KeycloakIdentityProvider(
                new KeycloakProperties(
                        URI.create("http://localhost:" + closedPort),
                        properties.realm(),
                        properties.clientId(),
                        properties.clientSecret()),
                Clock.systemUTC());

        assertThatThrownBy(() -> unreachable.authenticate("rita@example.test", "Secret-123"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        assertThatThrownBy(() -> unreachable.register("rita@example.test", "Secret-123"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @Test
    @Requirement("HE-28")
    void whenTheClientSecretIsWrong_thenItIsUnavailableAndNotAWrongPassword() {
        KeycloakIdentityProvider wrongSecret = new KeycloakIdentityProvider(
                new KeycloakProperties(
                        properties.url(),
                        properties.realm(),
                        properties.clientId(),
                        "a-wrong-secret-of-at-least-32-characters"),
                Clock.systemUTC());
        keycloak.register("rita@example.test", "Secret-123");

        assertThatThrownBy(() -> wrongSecret.authenticate("rita@example.test", "Secret-123"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @Test
    @Requirement("HE-28")
    void whenTheClientSecretIsNotSet_thenTheAdapterDoesNotStart() {
        KeycloakProperties noSecret =
                new KeycloakProperties(properties.url(), properties.realm(), properties.clientId(), null);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new KeycloakIdentityProvider(noSecret, Clock.systemUTC()));
    }
}
