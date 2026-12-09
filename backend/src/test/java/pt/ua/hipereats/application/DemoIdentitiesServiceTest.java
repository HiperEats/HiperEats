package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.InvalidAccountException;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * The identities of the demo accounts (HE-477): the demo data creates the accounts on the platform,
 * and this gives each one its identity in the identity provider, with the demo password.
 */
class DemoIdentitiesServiceTest {

    private static final String DOMAIN = "demo.hipereats.test";
    private static final String PASSWORD = "Demo-pass-1";
    private static final long AVEIRO = 1L;

    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final IdentityProvider identityProvider = mock(IdentityProvider.class);
    private final DemoIdentitiesService service = new DemoIdentitiesService(accounts, identityProvider);

    private static UserAccount account(String email, Role role) {
        Long store = role == Role.COURIER || role == Role.TECHNICIAN ? AVEIRO : null;
        return UserAccount.newAccount(email, "Demo account", role, store);
    }

    @Test
    @Requirement("HE-477")
    void whenTheDemoAccountsHaveNoIdentity_thenEachGetsOneWithTheDemoPassword() {
        given(accounts.findAll())
                .willReturn(List.of(
                        account("courier1.aveiro@demo.hipereats.test", Role.COURIER),
                        account("operator@demo.hipereats.test", Role.OPERATOR)));

        int created = service.registerDemoIdentities(DOMAIN, PASSWORD);

        assertThat(created).isEqualTo(2);
        then(identityProvider).should().register("courier1.aveiro@demo.hipereats.test", PASSWORD);
        then(identityProvider).should().register("operator@demo.hipereats.test", PASSWORD);
    }

    @Test
    @Requirement("HE-477")
    void whenAnAccountIsNotADemoAccount_thenItsIdentityIsLeftAlone() {
        given(accounts.findAll())
                .willReturn(List.of(
                        account("admin@hipereats.test", Role.ADMIN),
                        account("rita@notdemo.hipereats.test", Role.COURIER)));

        int created = service.registerDemoIdentities(DOMAIN, PASSWORD);

        assertThat(created).isZero();
        then(identityProvider).should(never()).register(anyString(), anyString());
    }

    /** A restart, or someone who changed the password of a demo account: its password stays. */
    @Test
    @Requirement("HE-477")
    void whenADemoIdentityAlreadyExists_thenItKeepsItsPasswordAndTheOthersAreStillCreated() {
        given(accounts.findAll())
                .willReturn(List.of(
                        account("courier1.aveiro@demo.hipereats.test", Role.COURIER),
                        account("courier2.aveiro@demo.hipereats.test", Role.COURIER)));
        willThrow(new EmailAlreadyUsedException("courier1.aveiro@demo.hipereats.test"))
                .given(identityProvider)
                .register(eq("courier1.aveiro@demo.hipereats.test"), anyString());

        int created = service.registerDemoIdentities(DOMAIN, PASSWORD);

        assertThat(created).isEqualTo(1);
        then(identityProvider).should().register("courier2.aveiro@demo.hipereats.test", PASSWORD);
    }

    /**
     * An admin never gets the shared demo password, even in the demo domain: after the identities
     * are erased, anyone who knows DEMO_PASSWORD would otherwise log in as that admin.
     */
    @Test
    @Requirement("HE-477")
    void whenADemoDomainAccountIsAnAdmin_thenItGetsNoIdentityWithTheDemoPassword() {
        given(accounts.findAll())
                .willReturn(List.of(
                        account("admin@demo.hipereats.test", Role.ADMIN),
                        account("operator@demo.hipereats.test", Role.OPERATOR)));

        int created = service.registerDemoIdentities(DOMAIN, PASSWORD);

        assertThat(created).isEqualTo(1);
        then(identityProvider).should(never()).register(eq("admin@demo.hipereats.test"), anyString());
    }

    /** One account the identity provider refuses does not leave the accounts after it without one. */
    @Test
    @Requirement("HE-477")
    void whenTheIdentityProviderRefusesOneAccount_thenTheOthersStillGetTheirIdentity() {
        given(accounts.findAll())
                .willReturn(List.of(
                        account("courier1.aveiro@demo.hipereats.test", Role.COURIER),
                        account("courier2.aveiro@demo.hipereats.test", Role.COURIER)));
        willThrow(new InvalidAccountException("Refused by the identity provider"))
                .given(identityProvider)
                .register(eq("courier1.aveiro@demo.hipereats.test"), anyString());

        int created = service.registerDemoIdentities(DOMAIN, PASSWORD);

        assertThat(created).isEqualTo(1);
        then(identityProvider).should().register("courier2.aveiro@demo.hipereats.test", PASSWORD);
    }

    /** With the identity provider down every account would fail: it stops at the first one. */
    @Test
    @Requirement("HE-477")
    void whenTheIdentityProviderIsUnavailable_thenItStopsAtTheFirstAccount() {
        given(accounts.findAll())
                .willReturn(List.of(
                        account("courier1.aveiro@demo.hipereats.test", Role.COURIER),
                        account("courier2.aveiro@demo.hipereats.test", Role.COURIER)));
        willThrow(new IdentityProviderUnavailableException("Keycloak could not be reached"))
                .given(identityProvider)
                .register(eq("courier1.aveiro@demo.hipereats.test"), anyString());

        assertThatThrownBy(() -> service.registerDemoIdentities(DOMAIN, PASSWORD))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        then(identityProvider).should(never()).register(eq("courier2.aveiro@demo.hipereats.test"), anyString());
    }
}
