package pt.ua.hipereats.application.port.in;

import java.util.Optional;
import pt.ua.hipereats.domain.account.Role;

/**
 * Inbound port: the role of the person behind a token (HE-195). The role comes from the platform's
 * own accounts, never from the identity provider: Keycloak says who the person is, the platform
 * decides what they can do.
 */
public interface AccountRoleQuery {

    /** The role of the account with this email; empty when the email has no account. */
    Optional<Role> roleOf(String email);
}
