package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.Session;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.IssuedToken;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

class AccountServiceTest {

    private static final Instant EXPIRES_AT = Instant.parse("2026-11-26T18:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");

    /** Fake of the repository port, in memory. */
    private static class FakeAccounts implements UserAccountRepository {
        final List<UserAccount> accounts = new ArrayList<>();

        @Override
        public Optional<UserAccount> findByEmail(String email) {
            return accounts.stream().filter(a -> a.email().equals(email)).findFirst();
        }

        @Override
        public Optional<UserAccount> findById(long id) {
            return accounts.stream().filter(a -> a.id() == id).findFirst();
        }

        @Override
        public UserAccount save(UserAccount account) {
            if (account.id() != null) {
                accounts.replaceAll(a -> a.id().equals(account.id()) ? account : a);
                return account;
            }
            UserAccount saved = new UserAccount((long) accounts.size() + 1, account.email(),
                    account.role(), account.active(), account.deactivatedAt());
            accounts.add(saved);
            return saved;
        }

        @Override
        public List<UserAccount> lockActiveAdmins() {
            return accounts.stream().filter(a -> a.role() == Role.ADMIN && a.active()).toList();
        }

        @Override
        public List<UserAccount> findAll() {
            return List.copyOf(accounts);
        }
    }

    /**
     * Fake of the identity provider port (Keycloak in the application): it knows the password of
     * each identity and issues a token that names the email.
     */
    private static class FakeIdentityProvider implements IdentityProvider {
        final Map<String, String> passwords = new HashMap<>();
        boolean down;

        @Override
        public IssuedToken authenticate(String email, String password) {
            if (down) {
                throw new IdentityProviderUnavailableException("Keycloak could not be reached");
            }
            if (password == null || !password.equals(passwords.get(email))) {
                throw new InvalidCredentialsException();
            }
            return new IssuedToken("token-of-" + email, EXPIRES_AT);
        }

        @Override
        public void register(String email, String password) {
            passwords.put(email, password);
        }
    }

    private final FakeAccounts accounts = new FakeAccounts();
    private final FakeIdentityProvider identities = new FakeIdentityProvider();
    private final AccountService service = new AccountService(accounts, identities, Clock.fixed(NOW, ZoneOffset.UTC));

    /** An account on the platform and its identity, with this password, in the identity provider. */
    private UserAccount givenAccount(String email, String password, Role role) {
        identities.register(email, password);
        return accounts.save(UserAccount.newAccount(email, role));
    }

    @Test
    void whenPasswordIsRight_thenASessionWithTheRoleIsOpened() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        Session session = service.logIn("rita@example.test", "Secret-123");

        assertThat(session.role()).isEqualTo(Role.COURIER);
        assertThat(session.email()).isEqualTo("rita@example.test");
        assertThat(session.accessToken()).isEqualTo("token-of-rita@example.test");
        assertThat(session.expiresAt()).isEqualTo(EXPIRES_AT);
    }

    @Test
    void whenPasswordIsWrong_thenLogInIsRefused() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        assertThatThrownBy(() -> service.logIn("rita@example.test", "wrong-password"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void whenEmailIsUnknown_thenLogInIsRefusedTheSameWay() {
        assertThatThrownBy(() -> service.logIn("nobody@example.test", "Secret-123"))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage(new InvalidCredentialsException().getMessage());
    }

    @Test
    @Requirement("HE-195")
    void whenTheIdentityExistsButHasNoAccountOnThePlatform_thenLogInIsRefusedLikeAWrongPassword() {
        identities.register("stranger@example.test", "Secret-123");

        assertThatThrownBy(() -> service.logIn("stranger@example.test", "Secret-123"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @Requirement("HE-195")
    void whenTheRoleIsChangedOnThePlatform_thenTheSessionHasTheNewRole() {
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        accounts.save(new UserAccount(rita.id(), rita.email(), Role.TECHNICIAN, true, null));

        assertThat(service.logIn("rita@example.test", "Secret-123").role()).isEqualTo(Role.TECHNICIAN);
    }

    @Test
    @Requirement("HE-195")
    void whenTheIdentityProviderIsDown_thenLogInFailsAsUnavailable() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        identities.down = true;

        assertThatThrownBy(() -> service.logIn("rita@example.test", "Secret-123"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @Test
    @Requirement("HE-195")
    void whenTheRoleOfAnEmailIsAsked_thenItComesFromTheAccount() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        assertThat(service.roleOf(" Rita@Example.test")).contains(Role.COURIER);
        assertThat(service.roleOf("nobody@example.test")).isEmpty();
    }

    @Test
    void whenEmailIsTypedWithCapitals_thenLogInSucceeds() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        Session session = service.logIn(" Rita@Example.test", "Secret-123");

        assertThat(session.email()).isEqualTo("rita@example.test");
    }

    @Test
    void whenEmailOrPasswordIsMissing_thenLogInIsRefused() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        assertThatThrownBy(() -> service.logIn(null, "Secret-123")).isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> service.logIn("rita@example.test", null))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @Requirement("HE-36")
    void whenAdminDeactivatesAnAccount_thenItIsSavedAsInactive() {
        givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        UserAccount result = service.setActive(rita.id(), false, "sofia@example.test");

        assertThat(result.active()).isFalse();
        assertThat(accounts.findByEmail("rita@example.test")).get().extracting(UserAccount::active).isEqualTo(false);
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsDeactivated_thenItCannotLogInEvenWithTheRightPassword() {
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        service.setActive(rita.id(), false, "sofia@example.test");

        assertThatThrownBy(() -> service.logIn("rita@example.test", "Secret-123"))
                .isInstanceOf(AccountDeactivatedException.class);
    }

    @Test
    @Requirement("HE-36")
    void whenDeactivatedAccountIsReactivated_thenItCanLogInAgain() {
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        service.setActive(rita.id(), false, "sofia@example.test");

        service.setActive(rita.id(), true, "sofia@example.test");

        assertThat(service.logIn("rita@example.test", "Secret-123").role()).isEqualTo(Role.COURIER);
    }

    @Test
    @Requirement("HE-36")
    void whenDeactivatedAccountTriesAWrongPassword_thenTheAnswerIsTheUsualWrongPassword() {
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        service.setActive(rita.id(), false, "sofia@example.test");

        // Saying "deactivated" only to whoever knows the password reveals nothing new.
        assertThatThrownBy(() -> service.logIn("rita@example.test", "wrong-password"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @Requirement("HE-36")
    void whenAdminTriesToDeactivateTheirOwnAccount_thenItIsRefused() {
        UserAccount sofia = givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);

        assertThatThrownBy(() -> service.setActive(sofia.id(), false, "sofia@example.test"))
                .isInstanceOf(CannotDeactivateOwnAccountException.class);
        assertThat(accounts.findByEmail("sofia@example.test")).get().extracting(UserAccount::active).isEqualTo(true);
    }

    @Test
    @Requirement("HE-36")
    void whenAccountDoesNotExist_thenDeactivatingItFailsAsNotFound() {
        assertThatThrownBy(() -> service.setActive(99, false, "sofia@example.test"))
                .isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsActiveOrNot_thenTheStatusQueryTellsIt() {
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        Instant issuedAt = NOW.minusSeconds(60);
        assertThat(service.acceptsToken("rita@example.test", issuedAt)).isTrue();

        service.setActive(rita.id(), false, "sofia@example.test");

        assertThat(service.acceptsToken("rita@example.test", issuedAt)).isFalse();
        assertThat(service.acceptsToken("nobody@example.test", issuedAt)).isFalse();
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsDeactivated_thenTheTimeOfTheClockIsStored() {
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        UserAccount result = service.setActive(rita.id(), false, "sofia@example.test");

        assertThat(result.deactivatedAt()).isEqualTo(NOW);
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsActivatedAgain_thenTheTokensFromBeforeTheDeactivationStayRefused() {
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        service.setActive(rita.id(), false, "sofia@example.test");

        service.setActive(rita.id(), true, "sofia@example.test");

        assertThat(service.acceptsToken("rita@example.test", NOW.minusSeconds(60))).isFalse();
        assertThat(service.acceptsToken("rita@example.test", NOW.plusSeconds(60))).isTrue();
    }

    @Test
    @Requirement("HE-36")
    void whenAnotherAdminStaysActive_thenAnAdminCanBeDeactivated() {
        givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);
        UserAccount ana = givenAccount("ana@example.test", "Secret-789", Role.ADMIN);

        assertThat(service.setActive(ana.id(), false, "sofia@example.test").active()).isFalse();
    }

    @Test
    @Requirement("HE-36")
    void whenTheLastActiveAdminWouldBeDeactivated_thenItIsRefused() {
        // Sofia's own request is refused earlier; this is a request from an admin who was
        // deactivated meanwhile, for example by Sofia herself at the same moment.
        UserAccount sofia = givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);

        assertThatThrownBy(() -> service.setActive(sofia.id(), false, "ana@example.test"))
                .isInstanceOf(CannotDeactivateLastAdminException.class);
        assertThat(accounts.findByEmail("sofia@example.test")).get().extracting(UserAccount::active).isEqualTo(true);
    }

    @Test
    void whenAccountsAreListed_thenEveryAccountIsReturned() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);

        assertThat(service.listAccounts()).extracting(UserAccount::email)
                .containsExactly("rita@example.test", "sofia@example.test");
    }
}
