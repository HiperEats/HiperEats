package pt.ua.hipereats.adapters.in.startup;

import static org.assertj.core.api.Assertions.assertThat;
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
import pt.ua.hipereats.application.IdentityProviderUnavailableException;
import pt.ua.hipereats.application.PasswordRejectedException;
import pt.ua.hipereats.application.port.in.DemoIdentitiesUseCase;

/** The identities of the demo accounts, from DEMO_PASSWORD (HE-477). */
class DemoIdentitiesInitializerTest {

    private final DemoIdentitiesUseCase demoIdentities = mock(DemoIdentitiesUseCase.class);

    private void startWith(String password) throws Exception {
        startWith("demo.hipereats.test", password);
    }

    private void startWith(String emailDomain, String password) throws Exception {
        new DemoIdentitiesInitializer(demoIdentities, new DemoProperties(emailDomain, password)).run(null);
    }

    @Test
    @Requirement("HE-477")
    void whenTheDemoPasswordIsConfigured_thenTheDemoAccountsGetTheirIdentities() throws Exception {
        startWith("Demo-pass-1");

        then(demoIdentities).should().registerDemoIdentities("demo.hipereats.test", "Demo-pass-1");
    }

    /** The tests, and any installation without demo data, set no demo password. */
    @ParameterizedTest
    @NullAndEmptySource
    @Requirement("HE-477")
    void whenNoDemoPasswordIsConfigured_thenNoIdentityIsCreated(String password) throws Exception {
        startWith(password);

        then(demoIdentities).should(never()).registerDemoIdentities(anyString(), anyString());
    }

    /** Without a domain no account can be told apart as a demo account: none gets the demo password. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    @Requirement("HE-477")
    void whenNoDemoEmailDomainIsConfigured_thenNoIdentityIsCreated(String emailDomain) throws Exception {
        startWith(emailDomain, "Demo-pass-1");

        then(demoIdentities).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-477")
    void whenKeycloakIsDownAtStartUp_thenTheBackendStillStarts() {
        given(demoIdentities.registerDemoIdentities(anyString(), anyString()))
                .willThrow(new IdentityProviderUnavailableException("Keycloak could not be reached"));

        assertThatNoException().isThrownBy(() -> startWith("Demo-pass-1"));
    }

    @Test
    @Requirement("HE-477")
    void whenTheDemoPasswordBreaksThePolicy_thenTheBackendStillStarts() {
        given(demoIdentities.registerDemoIdentities(anyString(), anyString()))
                .willThrow(new PasswordRejectedException("Password too short"));

        assertThatNoException().isThrownBy(() -> startWith("short"));
    }

    @Test
    @Requirement("HE-477")
    void whenThePropertiesArePrinted_thenThePasswordIsNotShown() {
        String text = new DemoProperties("demo.hipereats.test", "Demo-pass-1").toString();

        assertThat(text).contains("demo.hipereats.test").doesNotContain("Demo-pass-1");
    }
}
