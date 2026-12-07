package pt.ua.hipereats.adapters.out.identity;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.IdentityProviderUnavailableException;
import pt.ua.hipereats.application.InvalidCredentialsException;
import pt.ua.hipereats.application.PasswordRejectedException;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.IssuedToken;
import pt.ua.hipereats.domain.account.InvalidAccountException;

/**
 * Keycloak as the identity provider (HE-195), through its HTTP API:
 *
 * <ul>
 *   <li>logging in asks the token endpoint of the realm for a token with the email and password
 *       (direct access grant of the confidential client {@code hipereats-backend});</li>
 *   <li>creating an identity uses the Admin API with the client's own service account, which has
 *       only the roles to manage users. Keycloak checks the password policy of the realm.</li>
 * </ul>
 * Every request has the timeouts of {@link KeycloakHttp}.
 * Passwords are only passed on to Keycloak; they are never logged or stored here.
 */
@Component
public class KeycloakIdentityProvider implements IdentityProvider {

    /** The OAuth error Keycloak answers for a wrong password, an unknown user or a disabled one. */
    static final String INVALID_GRANT = "invalid_grant";

    private final KeycloakProperties properties;
    private final RestClient http;
    private final Clock clock;

    public KeycloakIdentityProvider(KeycloakProperties properties, Clock clock) {
        properties.requireClientSecret();
        this.properties = properties;
        this.http = RestClient.builder()
                .requestFactory(KeycloakHttp.requestFactory())
                .build();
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
            throw new IdentityProviderUnavailableException(
                    "Keycloak refused the log-in request: " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            throw new IdentityProviderUnavailableException("Keycloak could not be reached", e);
        }
    }

    @Override
    public void register(String email, String password) {
        Map<String, Object> user = Map.of(
                "username",
                email,
                "email",
                email,
                "enabled",
                true,
                "emailVerified",
                true,
                "credentials",
                List.of(Map.of("type", "password", "value", password, "temporary", false)));
        try {
            http.post()
                    .uri(properties.usersUri())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceAccountToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(user)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                throw new EmailAlreadyUsedException(email);
            }
            String reason = errorOf(e);
            if (e.getStatusCode() == HttpStatus.BAD_REQUEST
                    && reason.toLowerCase(Locale.ROOT).contains("password")) {
                throw new PasswordRejectedException(reason);
            }
            if (e.getStatusCode() == HttpStatus.BAD_REQUEST) {
                // Retrying would not help: the data was refused, for example an email Keycloak's user
                // profile does not accept.
                throw new InvalidAccountException("The identity provider refused the account: " + reason);
            }
            throw new IdentityProviderUnavailableException(
                    "Keycloak refused to create the user: " + e.getStatusCode() + " " + reason, e);
        } catch (RestClientException e) {
            throw new IdentityProviderUnavailableException("Keycloak could not be reached", e);
        }
    }

    @Override
    public void remove(String email) {
        String token;
        try {
            token = serviceAccountToken();
            List<Map<String, Object>> users = http.get()
                    .uri(properties.usersUri() + "?exact=true&email={email}", email)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            for (Map<String, Object> user : users == null ? List.<Map<String, Object>>of() : users) {
                http.delete()
                        .uri(properties.usersUri() + "/{id}", user.get("id"))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .retrieve()
                        .toBodilessEntity();
            }
        } catch (HttpClientErrorException.NotFound e) {
            // Already gone: nothing to remove.
        } catch (RestClientException e) {
            throw new IdentityProviderUnavailableException("Keycloak could not be reached", e);
        }
    }

    /** A token of the backend's own service account, for the Admin API. */
    private String serviceAccountToken() {
        return requestToken(clientForm("client_credentials")).accessToken();
    }

    private TokenResponse requestToken(MultiValueMap<String, String> form) {
        TokenResponse token = http.post()
                .uri(properties.tokenUri())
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

    /**
     * The reason Keycloak gives for refusing a request, such as
     * {@code invalidPasswordMinLengthMessage} for a password of the Admin API; "" when it gives none.
     * It never contains the password.
     */
    private static String errorOf(HttpClientErrorException e) {
        try {
            AdminError error = e.getResponseBodyAs(AdminError.class);
            if (error == null) {
                return "";
            }
            return Stream.of(error.errorMessage(), error.errorDescription(), error.error())
                    .filter(text -> text != null && !text.isBlank())
                    .findFirst()
                    .orElse("");
        } catch (RuntimeException unreadable) {
            return "";
        }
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
    record TokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") long expiresIn) {}

    /** An OAuth error answer, such as {@code {"error": "invalid_grant", ...}}. */
    record OAuthError(String error) {}

    /** An error answer of the Admin API, such as {@code {"errorMessage": "...", ...}}. */
    record AdminError(
            String errorMessage,
            @JsonProperty("error_description") String errorDescription,
            String error) {}
}
