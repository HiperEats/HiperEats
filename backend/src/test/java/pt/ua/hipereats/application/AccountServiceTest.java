package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.Session;
import pt.ua.hipereats.application.port.out.IssuedToken;
import pt.ua.hipereats.application.port.out.PasswordHasher;
import pt.ua.hipereats.application.port.out.TokenIssuer;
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
                    account.passwordHash(), account.role(), account.active(), account.deactivatedAt());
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

    /** Fake hasher: the "hash" of a password is the password with a prefix. Counts the checks. */
    private static class FakeHasher implements PasswordHasher {
        private int checks;

        @Override
        public String hash(String rawPassword) {
            return "hashed:" + rawPassword;
        }

        @Override
        public boolean matches(String rawPassword, String hash) {
            checks++;
            return hash.equals("hashed:" + rawPassword);
        }
    }

    /** Fake token issuer: the token names the account and its role. */
    private static class FakeTokens implements TokenIssuer {
        @Override
        public IssuedToken issue(UserAccount account) {
            return new IssuedToken("token-of-" + account.email() + "-" + account.role(), EXPIRES_AT);
        }
    }

    private final FakeAccounts accounts = new FakeAccounts();
    private final FakeHasher hasher = new FakeHasher();
    private final AccountService service = new AccountService(accounts, hasher, new FakeTokens(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    private UserAccount givenAccount(String email, String password, Role role) {
        return accounts.save(UserAccount.newAccount(email, "hashed:" + password, role));
    }

    @Test
    void whenPasswordIsRight_thenASessionWithTheRoleIsOpened() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        Session session = service.logIn("rita@example.test", "Secret-123");

        assertThat(session.role()).isEqualTo(Role.COURIER);
        assertThat(session.email()).isEqualTo("rita@example.test");
        assertThat(session.accessToken()).isEqualTo("token-of-rita@example.test-COURIER");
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

    /** Checking a password is slow on purpose (bcrypt): skipping it would tell by the time which emails exist. */
    @Test
    void whenEmailIsUnknown_thenAPasswordIsStillChecked() {
        assertThatThrownBy(() -> service.logIn("nobody@example.test", "Secret-123"))
                .isInstanceOf(InvalidCredentialsException.class);

        assertThat(hasher.checks).isEqualTo(1);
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
