package pt.ua.hipereats.application.port.in;

import java.time.Instant;

/**
 * Inbound port: whether an account may still use the platform. Checked on every request, so a
 * deactivated person loses access at once, not when their token expires.
 */
public interface AccountStatusQuery {

    /**
     * False for a deactivated account, for an email with no account, and for a token issued before
     * the account was last deactivated, even if it was activated again since.
     *
     * @param issuedAt the issue time of the token; null if the token has none
     */
    boolean acceptsToken(String email, Instant issuedAt);
}
