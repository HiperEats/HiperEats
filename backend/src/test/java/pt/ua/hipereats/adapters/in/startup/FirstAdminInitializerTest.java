package pt.ua.hipereats.adapters.in.startup;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.IdentityProviderUnavailableException;
import pt.ua.hipereats.application.port.in.FirstAdminUseCase;
import pt.ua.hipereats.domain.account.InvalidAccountException;

/** The first admin of a new installation, from FIRST_ADMIN_EMAIL and FIRST_ADMIN_PASSWORD (HE-35). */
class FirstAdminInitializerTest {

    private final FirstAdminUseCase firstAdmin = mock(FirstAdminUseCase.class);

    private void startWith(String email, String password) throws Exception {
        new FirstAdminInitializer(firstAdmin, new FirstAdminProperties(email, password)).run(null);
    }

    @Test
    @Requirement("HE-35")
    void whenTheFirstAdminIsConfigured_thenItIsCreatedUnlessThePlatformHasAnAdmin() throws Exception {
        startWith("admin@example.test", "First-admin-1");

        then(firstAdmin).should().createFirstAdminIfNone("admin@example.test", "First-admin-1");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    @Requirement("HE-35")
    void whenNoEmailIsConfigured_thenNoAdminIsCreated(String email) throws Exception {
        startWith(email, "First-admin-1");

        then(firstAdmin).should(never()).createFirstAdminIfNone(anyString(), anyString());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @Requirement("HE-35")
    void whenNoPasswordIsConfigured_thenNoAdminIsCreated(String password) throws Exception {
        startWith("admin@example.test", password);

        then(firstAdmin).should(never()).createFirstAdminIfNone(anyString(), anyString());
    }

    @Test
    @Requirement("HE-35")
    void whenKeycloakIsDownAtStartUp_thenTheBackendStillStarts() {
        given(firstAdmin.createFirstAdminIfNone("admin@example.test", "First-admin-1"))
                .willThrow(new IdentityProviderUnavailableException("Keycloak could not be reached"));

        assertThatNoException().isThrownBy(() -> startWith("admin@example.test", "First-admin-1"));
    }

    @Test
    @Requirement("HE-35")
    void whenThePropertiesArePrinted_thenThePasswordIsNotShown() {
        String text = new FirstAdminProperties("admin@example.test", "First-admin-1").toString();

        org.assertj.core.api.Assertions.assertThat(text)
                .contains("admin@example.test")
                .doesNotContain("First-admin-1");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("badConfigurations")
    @Requirement("HE-35")
    void whenTheFirstAdminConfigurationIsWrong_thenTheBackendStillStarts(RuntimeException refusal) {
        given(firstAdmin.createFirstAdminIfNone(anyString(), anyString())).willThrow(refusal);

        assertThatNoException().isThrownBy(() -> startWith("admin", "First-admin-1"));
    }

    static java.util.stream.Stream<RuntimeException> badConfigurations() {
        return java.util.stream.Stream.of(
                new InvalidAccountException("Not an email address: admin"),
                new EmailAlreadyUsedException("admin@example.test"));
    }
}
