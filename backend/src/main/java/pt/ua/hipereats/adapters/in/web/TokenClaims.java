package pt.ua.hipereats.adapters.in.web;

import org.springframework.security.oauth2.jwt.Jwt;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * Reads who a Keycloak access token is for (HE-195). The platform links its accounts to the
 * identities of Keycloak by the email, the login name; Keycloak's own user id ({@code sub}) is not
 * used.
 */
final class TokenClaims {

    static final String EMAIL = "email";
    static final String USERNAME = "preferred_username";
    /** The client the token was issued to ("authorized party"). */
    static final String AUTHORIZED_PARTY = "azp";

    private TokenClaims() {
    }

    /**
     * The email of the token, normalized as the accounts store it; the username when the token has
     * no email claim (in the realm the username is the email); "" when it has neither.
     */
    static String email(Jwt token) {
        String email = token.getClaimAsString(EMAIL);
        if (email == null || email.isBlank()) {
            email = token.getClaimAsString(USERNAME);
        }
        return UserAccount.normalizeEmail(email);
    }
}
