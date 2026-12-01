package pt.ua.hipereats.application;

/**
 * The identity provider (Keycloak) did not answer, or answered with an error that is not about the
 * credentials. Answered with 503: the person did nothing wrong and can try again.
 */
public class IdentityProviderUnavailableException extends RuntimeException {

    public IdentityProviderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    public IdentityProviderUnavailableException(String message) {
        super(message);
    }
}
