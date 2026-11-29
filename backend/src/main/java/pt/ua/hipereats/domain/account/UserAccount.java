package pt.ua.hipereats.domain.account;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A person's account: they log in with the email and password and get the access of their role.
 * The email is the login name, stored trimmed and in lower case, so "Rita@Example.test" and
 * "rita@example.test" are the same account.
 *
 * @param id           null until the account is saved
 * @param passwordHash the password hashed by the password hasher; never the password itself
 * @param active        false once an admin deactivates the account: it can no longer log in (HE-36)
 * @param deactivatedAt when the account was last deactivated, kept after it is activated again;
 *                      null if it never was
 */
public record UserAccount(Long id, String email, String passwordHash, Role role, boolean active,
                          Instant deactivatedAt) {

    /** Something before and after one "@"; the real check is that the person receives mail there. */
    private static final Pattern EMAIL_FORMAT = Pattern.compile("[^@\\s]+@[^@\\s]+");

    public UserAccount {
        email = normalizeEmail(email);
        if (!EMAIL_FORMAT.matcher(email).matches()) {
            throw new IllegalArgumentException("Not an email address: " + email);
        }
        if (passwordHash == null || passwordHash.isBlank()) {
            throw new IllegalArgumentException("passwordHash is required");
        }
        if (role == null) {
            throw new IllegalArgumentException("role is required");
        }
    }

    /** A new account, not saved yet. It starts active. */
    public static UserAccount newAccount(String email, String passwordHash, Role role) {
        return new UserAccount(null, email, passwordHash, role, true, null);
    }

    /** The same account, deactivated at the given time. */
    public UserAccount deactivate(Instant at) {
        return new UserAccount(id, email, passwordHash, role, false, at);
    }

    /** The same account, active again. The tokens issued before its deactivation stay refused. */
    public UserAccount activate() {
        return new UserAccount(id, email, passwordHash, role, true, deactivatedAt);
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

    /** Never prints the password hash (it would end up in logs). */
    @Override
    public String toString() {
        return "UserAccount[id=" + id + ", email=" + email + ", role=" + role + ", active=" + active + "]";
    }
}
