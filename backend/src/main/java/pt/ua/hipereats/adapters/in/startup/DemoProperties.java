package pt.ua.hipereats.adapters.in.startup;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The demo accounts (HE-477): the demo data ({@code db/demo}) creates them with an email in
 * {@code emailDomain}, and at start-up they get their identity in Keycloak with DEMO_PASSWORD
 * ({@code .env} in Docker Compose). Without a password no identity is created.
 *
 * @param password the password of every demo account; it must meet the password policy of the realm
 *                 (at least 8 characters, not the email)
 */
@ConfigurationProperties("hipereats.demo")
public record DemoProperties(String emailDomain, String password) {

    /** Never prints the password. */
    @Override
    public String toString() {
        return "DemoProperties[emailDomain=" + emailDomain + "]";
    }
}
