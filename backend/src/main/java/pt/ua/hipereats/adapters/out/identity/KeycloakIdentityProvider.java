package pt.ua.hipereats.adapters.out.identity;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.IdentityProviderUnavailableException;
import pt.ua.hipereats.application.InvalidCredentialsException;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.IssuedToken;

/**
 * Keycloak as the identity provider (HE-195), through its HTTP API:
 *
 * <ul>
 *   <li>logging in asks the token endpoint of the realm for a token with the email and password
 *       (direct access grant of the confidential client {@code hipereats-backend});</li>
 *   <li>creating an identity uses the Admin API with the client's own service account, which has
 *       only the roles to manage users.</li>
 * </ul>
 * Passwords are only passed on to Keycloak; they are never logged or stored here.
 */
@Component
public class KeycloakIdentityProvider implements IdentityProvider {

    /** The OAuth error Keycloak answers for a wrong password, an unknown user or a disabled one. */
    static final String INVALID_GRANT = "invalid_grant";

    /** A log-in waits at most this long for Keycloak, then answers 503 instead of hanging. */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    private final KeycloakProperties properties;
    private final RestClient http;
    private final Clock clock;

    public KeycloakIdentityProvider(KeycloakProperties properties, Clock clock) {
        properties.requireClientSecret();
        this.properties = properties;
        // The JDK client, not HttpURLConnection: that one cannot read the body of a 401, where
        // Keycloak says whether the password was wrong.
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        requests.setReadTimeout(READ_TIMEOUT);
        this.http = RestClient.builder().requestFactory(requests).build();
        this.clock = clock;
    }

    @Override
    public IssuedToken authenticate(String email, String password) {
        if (email == null || email.isBlank() || password == null || password.isEmpty()) {
            throw new InvalidCredentialsException();
        }
        MultiValueMap<String, String> form = clientForm("password");
        form.add("username", email);
        form.add("password", password);
        try {
            return issued(requestToken(form));
        } catch (HttpClientErrorException e) {
            if (isInvalidGrant(e)) {
                throw new InvalidCredentialsException();
            }
            throw new IdentityProviderUnavailableException("Keycloak refused the log-in request: " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            throw new IdentityProviderUnavailableException("Keycloak could not be reached", e);
        }
    }

    @Override
    public void register(String email, String password) {
        Map<String, Object> user = Map.of(
                "username", email,
                "email", email,
                "enabled", true,
                "emailVerified", true,
                "credentials", List.of(Map.of("type", "password", "value", password, "temporary", false)));
        try {
            http.post().uri(properties.usersUri())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceAccountToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(user)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                throw new EmailAlreadyUsedException(email);
            }
            throw new IdentityProviderUnavailableException("Keycloak refused to create the user: " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            throw new IdentityProviderUnavailableException("Keycloak could not be reached", e);
        }
    }

    /** A token of the backend's own service account, for the Admin API. */
    private String serviceAccountToken() {
        return requestToken(clientForm("client_credentials")).accessToken();
    }

    private TokenResponse requestToken(MultiValueMap<String, String> form) {
        TokenResponse token = http.post().uri(properties.tokenUri())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(TokenResponse.class);
        if (token == null || token.accessToken() == null) {
            throw new IdentityProviderUnavailableException("Keycloak answered without an access token");
        }
        return token;
    }

    private MultiValueMap<String, String> clientForm(String grantType) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", grantType);
        form.add("client_id", properties.clientId());
        form.add("client_secret", properties.clientSecret());
        return form;
    }

    private IssuedToken issued(TokenResponse token) {
        return new IssuedToken(token.accessToken(), clock.instant().plusSeconds(token.expiresIn()));
    }

    private static boolean isInvalidGrant(HttpClientErrorException e) {
        try {
            OAuthError error = e.getResponseBodyAs(OAuthError.class);
            return error != null && INVALID_GRANT.equals(error.error());
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    /** The part of the token endpoint's answer the backend uses. */
    record TokenResponse(@JsonProperty("access_token") String accessToken,
                         @JsonProperty("expires_in") long expiresIn) {
    }

    /** An OAuth error answer, such as {@code {"error": "invalid_grant", ...}}. */
    record OAuthError(String error) {
    }
}
