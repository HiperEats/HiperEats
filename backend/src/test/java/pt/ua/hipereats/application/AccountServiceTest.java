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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import pt.ua.hipereats.application.port.in.NewAccount;
import pt.ua.hipereats.application.port.in.Session;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.IssuedToken;
import pt.ua.hipereats.application.port.out.StoreRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.InvalidAccountException;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.Store;
import pt.ua.hipereats.domain.fleet.StoreNotFoundException;
import pt.ua.hipereats.domain.fleet.StoreSummary;

class AccountServiceTest {

    private static final Instant EXPIRES_AT = Instant.parse("2026-11-26T18:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    private static final long AVEIRO = 1L;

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
            UserAccount saved = new UserAccount(
                    (long) accounts.size() + 1,
                    account.email(),
                    account.name(),
                    account.role(),
                    account.storeId(),
                    account.active(),
                    account.deactivatedAt());
            accounts.add(saved);
            return saved;
        }

        @Override
        public List<UserAccount> lockActiveAdmins() {
            return accounts.stream()
                    .filter(a -> a.role() == Role.ADMIN && a.active())
                    .toList();
        }

        @Override
        public List<UserAccount> findAll() {
            return List.copyOf(accounts);
        }

        @Override
        public boolean anyAdmin() {
            return accounts.stream().anyMatch(a -> a.role() == Role.ADMIN);
        }
    }

    /** Fake of the store port: only the store 1 (Aveiro) exists. */
    private static class FakeStores implements StoreRepository {
        @Override
        public Optional<Store> findAndLock(long storeId) {
            throw new UnsupportedOperationException("not used by the accounts");
        }

        @Override
        public boolean exists(long storeId) {
            return storeId == AVEIRO;
        }

        @Override
        public List<StoreSummary> listAll() {
            return List.of(new StoreSummary(AVEIRO, "Aveiro"));
        }
    }

    /**
     * Fake of the identity provider port (Keycloak in the application): it knows the password of
     * each identity and issues a token that names the email.
     */
    private static class FakeIdentityProvider implements IdentityProvider {
        final Map<String, String> passwords = new HashMap<>();
        boolean down;
        /** Creates the identity but its answer is lost, as after a read timeout. */
        boolean answerLost;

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
            if (down) {
                throw new IdentityProviderUnavailableException("Keycloak could not be reached");
            }
            if (passwords.containsKey(email)) {
                throw new EmailAlreadyUsedException(email);
            }
            if (password.length() < 8) {
                throw new PasswordRejectedException("invalidPasswordMinLengthMessage");
            }
            passwords.put(email, password);
            if (answerLost) {
                throw new IdentityProviderUnavailableException("Keycloak did not answer");
            }
        }

        @Override
        public void remove(String email) {
            passwords.remove(email);
        }
    }

    private final FakeAccounts accounts = new FakeAccounts();
    private final FakeIdentityProvider identities = new FakeIdentityProvider();
    private final AccountService service =
            new AccountService(accounts, identities, new FakeStores(), Clock.fixed(NOW, ZoneOffset.UTC));

    private static NewAccount newAccount(String email, Role role, Long storeId, String password) {
        return new NewAccount(email, "New user", role, storeId, password);
    }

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
    @Requirement("HE-28")
    void whenTheIdentityExistsButHasNoAccountOnThePlatform_thenLogInIsRefusedLikeAWrongPassword() {
        identities.register("stranger@example.test", "Secret-123");

        assertThatThrownBy(() -> service.logIn("stranger@example.test", "Secret-123"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @Requirement("HE-28")
    void whenTheRoleIsChangedOnThePlatform_thenTheSessionHasTheNewRole() {
        UserAccount rita = givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        accounts.save(new UserAccount(rita.id(), rita.email(), Role.TECHNICIAN, true, null));

        assertThat(service.logIn("rita@example.test", "Secret-123").role()).isEqualTo(Role.TECHNICIAN);
    }

    @Test
    @Requirement("HE-28")
    void whenTheIdentityProviderIsDown_thenLogInFailsAsUnavailable() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        identities.down = true;

        assertThatThrownBy(() -> service.logIn("rita@example.test", "Secret-123"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @Test
    @Requirement("HE-28")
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
        assertThat(accounts.findByEmail("rita@example.test"))
                .get()
                .extracting(UserAccount::active)
                .isEqualTo(false);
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
        assertThat(accounts.findByEmail("sofia@example.test"))
                .get()
                .extracting(UserAccount::active)
                .isEqualTo(true);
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

        assertThat(service.acceptsToken("rita@example.test", NOW.minusSeconds(60)))
                .isFalse();
        assertThat(service.acceptsToken("rita@example.test", NOW.plusSeconds(60)))
                .isTrue();
    }

    @Test
    @Requirement("HE-36")
    void whenAnotherAdminStaysActive_thenAnAdminCanBeDeactivated() {
        givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);
        UserAccount ana = givenAccount("ana@example.test", "Secret-789", Role.ADMIN);

        assertThat(service.setActive(ana.id(), false, "sofia@example.test").active())
                .isFalse();
    }

    @Test
    @Requirement("HE-36")
    void whenTheLastActiveAdminWouldBeDeactivated_thenItIsRefused() {
        // Sofia's own request is refused earlier; this is a request from an admin who was
        // deactivated meanwhile, for example by Sofia herself at the same moment.
        UserAccount sofia = givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);

        assertThatThrownBy(() -> service.setActive(sofia.id(), false, "ana@example.test"))
                .isInstanceOf(CannotDeactivateLastAdminException.class);
        assertThat(accounts.findByEmail("sofia@example.test"))
                .get()
                .extracting(UserAccount::active)
                .isEqualTo(true);
    }

    @Test
    void whenAccountsAreListed_thenEveryAccountIsReturned() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);
        givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);

        assertThat(service.listAccounts())
                .extracting(UserAccount::email)
                .containsExactly("rita@example.test", "sofia@example.test");
    }

    @Test
    @Requirement("HE-35")
    void whenAnAdminCreatesACourierAtAStore_thenTheAccountIsSavedAndItsIdentityCreated() {
        UserAccount rita = service.createAccount(newAccount(" Rita@Example.test", Role.COURIER, AVEIRO, "Secret-123"));

        assertThat(rita.id()).isNotNull();
        assertThat(rita.email()).isEqualTo("rita@example.test");
        assertThat(rita.storeId()).isEqualTo(AVEIRO);
        assertThat(accounts.findByEmail("rita@example.test")).isPresent();
        assertThat(service.logIn("rita@example.test", "Secret-123").role()).isEqualTo(Role.COURIER);
    }

    @Test
    @Requirement("HE-35")
    void whenTheStoreDoesNotExist_thenTheAccountIsRefusedAndNothingIsCreated() {
        assertThatThrownBy(
                        () -> service.createAccount(newAccount("rita@example.test", Role.COURIER, 99L, "Secret-123")))
                .isInstanceOf(StoreNotFoundException.class);
        assertThat(accounts.accounts).isEmpty();
        assertThat(identities.passwords).isEmpty();
    }

    @Test
    @Requirement("HE-35")
    void whenTheEmailIsAlreadyUsedOnThePlatform_thenTheAccountIsRefused() {
        givenAccount("rita@example.test", "Secret-123", Role.COURIER);

        assertThatThrownBy(
                        () -> service.createAccount(newAccount("RITA@example.test", Role.COURIER, AVEIRO, "Other-456")))
                .isInstanceOf(EmailAlreadyUsedException.class);
        assertThat(accounts.accounts).hasSize(1);
    }

    @Test
    @Requirement("HE-35")
    void whenTheEmailIsAlreadyUsedInTheIdentityProvider_thenTheAccountIsRefused() {
        identities.passwords.put("rita@example.test", "Secret-123");

        assertThatThrownBy(
                        () -> service.createAccount(newAccount("rita@example.test", Role.COURIER, AVEIRO, "Other-456")))
                .isInstanceOf(EmailAlreadyUsedException.class);
    }

    @Test
    @Requirement("HE-35")
    void whenTheIdentityProviderIsDown_thenTheAccountCreationFailsAsUnavailable() {
        identities.down = true;

        assertThatThrownBy(() ->
                        service.createAccount(newAccount("rita@example.test", Role.COURIER, AVEIRO, "Secret-123")))
                .isInstanceOf(IdentityProviderUnavailableException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    @Requirement("HE-35")
    void whenTheInitialPasswordIsMissing_thenTheAccountIsRefusedAndNothingIsCreated(String password) {
        assertThatThrownBy(() -> service.createAccount(newAccount("rita@example.test", Role.COURIER, AVEIRO, password)))
                .isInstanceOf(InvalidAccountException.class);
        assertThat(accounts.accounts).isEmpty();
    }

    @Test
    @Requirement("HE-35")
    void whenThePlatformHasNoAdmin_thenTheFirstAdminIsCreatedAndCanLogIn() {
        boolean created = service.createFirstAdminIfNone("Admin@Example.test", "First-admin-1");

        assertThat(created).isTrue();
        assertThat(service.logIn("admin@example.test", "First-admin-1").role()).isEqualTo(Role.ADMIN);
    }

    @Test
    @Requirement("HE-35")
    void whenThePlatformAlreadyHasAnAdmin_thenNoFirstAdminIsCreated() {
        givenAccount("sofia@example.test", "Secret-456", Role.ADMIN);

        boolean created = service.createFirstAdminIfNone("admin@example.test", "First-admin-1");

        assertThat(created).isFalse();
        assertThat(accounts.findByEmail("admin@example.test")).isEmpty();
    }

    @Test
    @Requirement("HE-35")
    void whenTheIdentityOfTheFirstAdminAlreadyExists_thenTheAccountIsCreatedAndThePasswordKept() {
        identities.passwords.put("admin@example.test", "Older-password-1");

        boolean created = service.createFirstAdminIfNone("admin@example.test", "First-admin-1");

        assertThat(created).isTrue();
        assertThat(service.logIn("admin@example.test", "Older-password-1").role())
                .isEqualTo(Role.ADMIN);
    }

    @Test
    @Requirement("HE-35")
    void whenTheIdentityIsCreatedButTheAnswerIsLost_thenItIsRemovedAndTheEmailCanBeCreatedAgain() {
        identities.answerLost = true;

        assertThatThrownBy(() ->
                        service.createAccount(newAccount("rita@example.test", Role.COURIER, AVEIRO, "Secret-123")))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        assertThat(identities.passwords).isEmpty();

        // The transaction rolls the account back (AccountCreationIT); this fake repository does not.
        accounts.accounts.clear();
        identities.answerLost = false;
        assertThat(service.createAccount(newAccount("rita@example.test", Role.COURIER, AVEIRO, "Secret-123"))
                        .id())
                .isNotNull();
    }
}
