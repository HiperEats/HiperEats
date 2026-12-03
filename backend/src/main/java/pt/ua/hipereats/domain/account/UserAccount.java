package pt.ua.hipereats.domain.account;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A person's account on the platform: what they can do (their role) and whether they still can.
 * Who they are is checked by the identity provider (Keycloak, HE-195), which keeps the password;
 * the platform links the two by the email.
 *
 * <p>The email is the login name, stored trimmed and in lower case, so "Rita@Example.test" and
 * "rita@example.test" are the same account.
 *
 * @param id            null until the account is saved
 * @param name          the person's name (HE-35); null for accounts created before names existed
 * @param storeId       the store a courier or technician works at (HE-35); null for the other roles
 * @param active        false once an admin deactivates the account: it can no longer log in (HE-36)
 * @param deactivatedAt when the account was last deactivated, kept after it is activated again;
 *                      null if it never was
 */
public record UserAccount(Long id, String email, String name, Role role, Long storeId, boolean active,
                          Instant deactivatedAt) {

    /** Something before and after one "@"; the real check is that the person receives mail there. */
    /** The longest email address (RFC 5321), as the column {@code user_accounts.email}. */
    public static final int MAX_EMAIL_LENGTH = 254;

    private static final Pattern EMAIL_FORMAT = Pattern.compile("[^@\\s]+@[^@\\s]+");

    public UserAccount {
        email = normalizeEmail(email);
        if (email.length() > MAX_EMAIL_LENGTH) {
            throw new InvalidAccountException("The email has more than " + MAX_EMAIL_LENGTH + " characters");
        }
        if (!EMAIL_FORMAT.matcher(email).matches()) {
            throw new InvalidAccountException("Not an email address: " + email);
        }
        if (role == null) {
            throw new InvalidAccountException("role is required");
        }
    }

    /** An account without a name or a store, as the accounts of before HE-35. */
    public UserAccount(Long id, String email, Role role, boolean active, Instant deactivatedAt) {
        this(id, email, null, role, null, active, deactivatedAt);
    }

    /** A new account without a name or a store, not saved yet; for the accounts of the tests. */
    public static UserAccount newAccount(String email, Role role) {
        return new UserAccount(null, email, role, true, null);
    }

    /**
     * A new account created by an admin (HE-35), not saved yet. It starts active. A courier or a
     * technician works at one store; an operator, a chain manager or an admin has no store.
     *
     * @throws InvalidAccountException when the email is invalid, the name is missing, or the store
     *         does not fit the role
     */
    public static UserAccount newAccount(String email, String name, Role role, Long storeId) {
        if (name == null || name.isBlank()) {
            throw new InvalidAccountException("The name is required");
        }
        if (role != null && role.belongsToStore() && storeId == null) {
            throw new InvalidAccountException("A " + role + " account needs a store");
        }
        if (role != null && !role.belongsToStore() && storeId != null) {
            throw new InvalidAccountException("A " + role + " account has no store");
        }
        return new UserAccount(null, email, name.strip(), role, storeId, true, null);
    }

    /** The same account, deactivated at the given time. */
    public UserAccount deactivate(Instant at) {
        return new UserAccount(id, email, name, role, storeId, false, at);
    }

    /** The same account, active again. The tokens issued before its deactivation stay refused. */
    public UserAccount activate() {
        return new UserAccount(id, email, name, role, storeId, true, deactivatedAt);
    }

    /**
     * Whether a token issued at this time still gives access: the account is active, and the token
     * was not issued before the account was last deactivated. Otherwise activating an account again
     * would also bring back every token it had, including one kept by someone else.
     *
     * <p>A token states its issue time in whole seconds, so one issued in the same second as the
     * deactivation may come from before it: only tokens from the next whole second on are accepted.
     *
     * @param issuedAt the issue time of the token ({@code iat}); null if the token has none
     */
    public boolean acceptsTokenIssuedAt(Instant issuedAt) {
        if (!active) {
            return false;
        }
        if (deactivatedAt == null) {
            return true;
        }
        Instant firstAcceptedSecond = deactivatedAt.truncatedTo(ChronoUnit.SECONDS).plusSeconds(1);
        return issuedAt != null && !issuedAt.isBefore(firstAcceptedSecond);
    }

    /** Trims and lower-cases an email, as it is stored; null becomes "". */
    public static String normalizeEmail(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }
}
