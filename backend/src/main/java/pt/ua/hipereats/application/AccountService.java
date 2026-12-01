package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.AccountRoleQuery;
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.ChangeAccountStatusUseCase;
import pt.ua.hipereats.application.port.in.ListAccountsQuery;
import pt.ua.hipereats.application.port.in.LogInUseCase;
import pt.ua.hipereats.application.port.in.Session;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.IssuedToken;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * Use cases of the accounts: logging in (HE-28), listing them, and deactivating them (HE-36).
 *
 * <p>Who the person is is checked by the identity provider (Keycloak, HE-195); what they can do is
 * decided here, from the platform's own accounts: their role, and whether they are still active.
 */
@Service
public class AccountService
        implements LogInUseCase, ListAccountsQuery, ChangeAccountStatusUseCase, AccountStatusQuery, AccountRoleQuery {

    private final UserAccountRepository accounts;
    private final IdentityProvider identityProvider;
    private final Clock clock;

    public AccountService(UserAccountRepository accounts, IdentityProvider identityProvider, Clock clock) {
        this.accounts = accounts;
        this.identityProvider = identityProvider;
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
}
