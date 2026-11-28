package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.ChangeAccountStatusUseCase;
import pt.ua.hipereats.application.port.in.ListAccountsQuery;
import pt.ua.hipereats.application.port.in.LogInUseCase;
import pt.ua.hipereats.application.port.in.Session;
import pt.ua.hipereats.application.port.out.IssuedToken;
import pt.ua.hipereats.application.port.out.PasswordHasher;
import pt.ua.hipereats.application.port.out.TokenIssuer;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/** Use cases of the accounts: logging in (HE-28), listing them, and deactivating them (HE-36). */
@Service
public class AccountService
        implements LogInUseCase, ListAccountsQuery, ChangeAccountStatusUseCase, AccountStatusQuery {

    private final UserAccountRepository accounts;
    private final PasswordHasher passwordHasher;
    private final TokenIssuer tokenIssuer;
    private final Clock clock;
    /**
     * Checked when the email has no account, so that the answer takes as long as a wrong password:
     * otherwise the time of the 401 would tell which emails have an account.
     */
    private final String dummyHash;

    public AccountService(UserAccountRepository accounts, PasswordHasher passwordHasher, TokenIssuer tokenIssuer,
                          Clock clock) {
        this.accounts = accounts;
        this.passwordHasher = passwordHasher;
        this.tokenIssuer = tokenIssuer;
        this.clock = clock;
        this.dummyHash = passwordHasher.hash("no-account-has-this-password");
    }

    @Override
    public Session logIn(String email, String password) {
        if (password == null) {
            throw new InvalidCredentialsException();
        }
        Optional<UserAccount> found = accounts.findByEmail(UserAccount.normalizeEmail(email));
        String hash = found.map(UserAccount::passwordHash).orElse(dummyHash);
        boolean passwordMatches = passwordHasher.matches(password, hash);
        UserAccount account = found.filter(a -> passwordMatches).orElseThrow(InvalidCredentialsException::new);
        if (!account.active()) {
            throw new AccountDeactivatedException();
        }
        IssuedToken token = tokenIssuer.issue(account);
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
}
