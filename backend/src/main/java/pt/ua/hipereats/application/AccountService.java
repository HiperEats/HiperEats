package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.AccountRoleQuery;
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.ChangeAccountStatusUseCase;
import pt.ua.hipereats.application.port.in.CreateAccountUseCase;
import pt.ua.hipereats.application.port.in.FirstAdminUseCase;
import pt.ua.hipereats.application.port.in.ListAccountsQuery;
import pt.ua.hipereats.application.port.in.LogInUseCase;
import pt.ua.hipereats.application.port.in.NewAccount;
import pt.ua.hipereats.application.port.in.Session;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.IssuedToken;
import pt.ua.hipereats.application.port.out.StoreRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.InvalidAccountException;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.StoreNotFoundException;

/**
 * Use cases of the accounts: logging in (HE-28), listing them, deactivating them (HE-36), and
 * creating them, with the first admin of a new installation (HE-35).
 *
 * <p>Who the person is is checked by the identity provider (Keycloak, HE-195); what they can do is
 * decided here, from the platform's own accounts: their role, and whether they are still active.
 */
@Service
public class AccountService
        implements LogInUseCase,
                ListAccountsQuery,
                ChangeAccountStatusUseCase,
                AccountStatusQuery,
                AccountRoleQuery,
                CreateAccountUseCase,
                FirstAdminUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(AccountService.class);
    private static final String FIRST_ADMIN_NAME = "Administrator";

    private final UserAccountRepository accounts;
    private final IdentityProvider identityProvider;
    private final StoreRepository stores;
    private final Clock clock;

    public AccountService(
            UserAccountRepository accounts, IdentityProvider identityProvider, StoreRepository stores, Clock clock) {
        this.accounts = accounts;
        this.identityProvider = identityProvider;
        this.stores = stores;
        this.clock = clock;
    }

    /**
     * The identity provider checks the email and password first, so a deactivated account is only
     * reported as such to someone who knows its password. An identity with no account on the
     * platform is refused like a wrong password.
     */
    @Override
    public Session logIn(String email, String password) {
        String normalized = UserAccount.normalizeEmail(email);
        IssuedToken token = identityProvider.authenticate(normalized, password);
        UserAccount account = accounts.findByEmail(normalized).orElseThrow(InvalidCredentialsException::new);
        if (!account.active()) {
            throw new AccountDeactivatedException();
        }
        return new Session(token.value(), token.expiresAt(), account.email(), account.role());
    }

    @Override
    public List<UserAccount> listAccounts() {
        return accounts.findAll();
    }

    /**
     * Deactivating an admin locks the active admins first, so that two admins who deactivate each
     * other at the same moment cannot both succeed: the second one sees that no other admin is left.
     */
    @Override
    @Transactional
    public UserAccount setActive(long accountId, boolean active, String requestedBy) {
        UserAccount account = accounts.findById(accountId).orElseThrow(() -> new AccountNotFoundException(accountId));
        if (active) {
            return accounts.save(account.activate());
        }
        if (account.email().equals(UserAccount.normalizeEmail(requestedBy))) {
            throw new CannotDeactivateOwnAccountException();
        }
        if (account.role() == Role.ADMIN && account.active() && noOtherActiveAdmin(account)) {
            throw new CannotDeactivateLastAdminException();
        }
        return accounts.save(account.deactivate(clock.instant()));
    }

    private boolean noOtherActiveAdmin(UserAccount admin) {
        return accounts.lockActiveAdmins().stream().allMatch(other -> other.id().equals(admin.id()));
    }

    @Override
    public boolean acceptsToken(String email, Instant issuedAt) {
        return accounts.findByEmail(UserAccount.normalizeEmail(email))
                .map(account -> account.acceptsTokenIssuedAt(issuedAt))
                .orElse(false);
    }

    @Override
    public Optional<Role> roleOf(String email) {
        return accounts.findByEmail(UserAccount.normalizeEmail(email)).map(UserAccount::role);
    }

    /**
     * The account is saved first and its identity created after, in the same transaction: when the
     * identity provider refuses the identity or cannot be reached, the account is rolled back, so no
     * account is left on the platform without its identity. When the answer of the identity provider
     * is lost (a timeout), the identity may exist all the same: it is removed, so the email can be
     * created again and no identity is left without its account.
     *
     * <p>The transaction, with the lock on the new email, stays open during the calls to the identity
     * provider (at most a few seconds, see KeycloakHttp). Creating accounts is rare and done by an
     * admin, so this is accepted to keep "both or neither" simple.
     */
    @Override
    @Transactional
    public UserAccount createAccount(NewAccount request) {
        if (request.password() == null || request.password().isBlank()) {
            throw new InvalidAccountException("The initial password is required");
        }
        UserAccount account =
                UserAccount.newAccount(request.email(), request.name(), request.role(), request.storeId());
        if (account.storeId() != null && !stores.exists(account.storeId())) {
            throw new StoreNotFoundException(account.storeId());
        }
        if (accounts.findByEmail(account.email()).isPresent()) {
            throw new EmailAlreadyUsedException(account.email());
        }
        UserAccount saved = accounts.save(account);
        try {
            identityProvider.register(saved.email(), request.password());
        } catch (IdentityProviderUnavailableException e) {
            removeIdentityIfCreated(saved.email(), e);
            throw e;
        }
        return saved;
    }

    private void removeIdentityIfCreated(String email, IdentityProviderUnavailableException failure) {
        try {
            identityProvider.remove(email);
        } catch (RuntimeException e) {
            failure.addSuppressed(e);
            LOG.error("The identity of {} may be left in the identity provider without its account", email, e);
        }
    }

    /**
     * When the identity already exists (for example the platform's database was erased but not
     * Keycloak's), the account is created and the identity keeps its own password.
     */
    @Override
    @Transactional
    public boolean createFirstAdminIfNone(String email, String password) {
        if (accounts.anyAdmin()) {
            return false;
        }
        UserAccount admin = accounts.save(UserAccount.newAccount(email, FIRST_ADMIN_NAME, Role.ADMIN, null));
        try {
            identityProvider.register(admin.email(), password);
        } catch (EmailAlreadyUsedException e) {
            LOG.warn("The identity of the first admin {} already exists; its password was not changed", admin.email());
        }
        return true;
    }
}
