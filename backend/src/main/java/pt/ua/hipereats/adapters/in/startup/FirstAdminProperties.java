package pt.ua.hipereats.adapters.in.startup;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The first admin of a new installation (HE-35), from FIRST_ADMIN_EMAIL and FIRST_ADMIN_PASSWORD
 * ({@code .env} in Docker Compose). Without them no admin is created.
 *
 * @param password the initial password of its identity in Keycloak; it must meet the password
 *                 policy of the realm (at least 8 characters, not the email)
 */
@ConfigurationProperties("hipereats.first-admin")
public record FirstAdminProperties(String email, String password) {

    /** Never prints the password. */
    @Override
    public String toString() {
        return "FirstAdminProperties[email=" + email + "]";
    }
}
