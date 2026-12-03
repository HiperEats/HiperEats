package pt.ua.hipereats.adapters.out.identity;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where Keycloak is and how the backend talks to it (HE-195). Keycloak checks who the user is; the
 * backend still decides what the user can do.
 *
 * <p>The client secret comes from the environment variable {@code KEYCLOAK_CLIENT_SECRET} (the
 * {@code .env} file in Docker Compose); it is never written in the repository. It is checked by
 * {@link KeycloakIdentityProvider}, the only class that uses it, so the web slice tests can build
 * the security configuration without it.
 *
 * @param url          base address of Keycloak, as the backend reaches it (for example
 *                     {@code http://keycloak:8080} in Docker Compose). The tokens carry the issuer
 *                     {@code <url>/realms/<realm>}, so it must be the same address that issues them.
 * @param realm        the realm of the platform's users
 * @param clientId     the confidential client of the backend
 * @param clientSecret the secret of that client
 */
@ConfigurationProperties("hipereats.keycloak")
public record KeycloakProperties(@DefaultValue("http://localhost:8081") URI url,
                                 @DefaultValue("hipereats") String realm,
                                 @DefaultValue("hipereats-backend") String clientId,
                                 String clientSecret) {

    /** A random secret has many characters; a short one is a placeholder left in {@code .env}. */
    static final int MIN_SECRET_LENGTH = 32;

    public KeycloakProperties {
        if (url == null || realm == null || realm.isBlank() || clientId == null || clientId.isBlank()) {
            throw new IllegalArgumentException("hipereats.keycloak.url, realm and client-id are required");
        }
    }

    /** The issuer ({@code iss}) of every token of the realm. */
    public String issuer() {
        return base() + "/realms/" + realm;
    }

    /** The public keys that sign the tokens of the realm. */
    public String jwkSetUri() {
        return issuer() + "/protocol/openid-connect/certs";
    }

    public String tokenUri() {
        return issuer() + "/protocol/openid-connect/token";
    }

    public String usersUri() {
        return base() + "/admin/realms/" + realm + "/users";
    }

    /** Fails when the secret is missing or still the short placeholder of {@code .env.example}. */
    void requireClientSecret() {
        if (clientSecret == null || clientSecret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalArgumentException("Set KEYCLOAK_CLIENT_SECRET to a random value of at least "
                    + MIN_SECRET_LENGTH + " characters (see .env.example)");
        }
    }

    private String base() {
        String text = url.toString();
        return text.endsWith("/") ? text.substring(0, text.length() - 1) : text;
    }
}
