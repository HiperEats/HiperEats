package pt.ua.hipereats.adapters.in.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import pt.ua.hipereats.adapters.out.identity.KeycloakHttp;
import pt.ua.hipereats.adapters.out.identity.KeycloakProperties;
import tools.jackson.databind.json.JsonMapper;

/**
 * Who can call what (HE-28).
 *
 * <ul>
 *   <li>Open to everyone: logging in ({@code POST /api/v1/sessions}), {@code /api/status},
 *       {@code /actuator/health}, the metrics that Prometheus reads ({@code /actuator/prometheus},
 *       HE-478: only on the management port, which Docker Compose does not publish) and the API documentation
 *       ({@code /v3/api-docs} and Swagger UI, HE-381).</li>
 *   <li>Everything else needs a valid access token of the Keycloak realm (HE-195):
 *       {@code Authorization: Bearer <token>}. Without one, or with a forged or expired one, one of
 *       another realm or client, or one whose email has no active account, the answer is 401.</li>
 *   <li>Keycloak only says who the person is. The role comes from the platform's own account
 *       ({@link AccountRolesConverter}) and is checked on each endpoint with {@code @PreAuthorize},
 *       next to the endpoint itself; a wrong role gets 403.</li>
 *   <li>A token that cannot be checked (database down, HE-36, or Keycloak down when its keys are
 *       fetched, HE-195) gets 503, not 401.</li>
 * </ul>
 * Stateless: no server session and no cookie, so there is no CSRF to protect against.
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(KeycloakProperties.class)
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, JsonMapper json, ObjectProvider<AccountRolesConverter> accountRoles) throws Exception {
        AuthenticationEntryPoint notAuthenticated = (request, response, exception) -> {
            response.setHeader("WWW-Authenticate", "Bearer");
            writeProblem(
                    response,
                    json,
                    HttpStatus.UNAUTHORIZED,
                    "Log in first and send the access token (Authorization: Bearer <token>).");
        };
        AccessDeniedHandler wrongRole = (request, response, exception) ->
                writeProblem(response, json, HttpStatus.FORBIDDEN, "Your role cannot do this.");

        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests.requestMatchers(HttpMethod.POST, "/api/v1/sessions")
                        .permitAll()
                        .requestMatchers("/api/status", "/actuator/health", "/actuator/health/**", "/healthz", "/error")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/prometheus")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/gbfs/*.json")
                        .permitAll()
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .oauth2ResourceServer(server -> server.jwt(jwt -> jwt.jwtAuthenticationConverter(rolesOf(accountRoles)))
                        .authenticationEntryPoint(notAuthenticated)
                        .accessDeniedHandler(wrongRole))
                .exceptionHandling(errors ->
                        errors.authenticationEntryPoint(notAuthenticated).accessDeniedHandler(wrongRole))
                .addFilterBefore(tokenCheckUnavailable(json), BearerTokenAuthenticationFilter.class)
                .build();
    }

    /**
     * Answers 503 with a ProblemDetail when a token cannot be checked, although nobody did anything
     * wrong, so the client keeps the token and tries again:
     *
     * <ul>
     *   <li>the account cannot be checked ({@link ActiveAccountTokenValidator},
     *       {@link AccountRolesConverter}), for example because the database is down (HE-36);</li>
     *   <li>the public keys of the realm cannot be fetched because Keycloak is down (HE-195). Spring
     *       Security turns that into an {@link AuthenticationServiceException} and rethrows it; a
     *       bad token is a different exception and still gets 401.</li>
     * </ul>
     * Without this filter both would leave the filters as a bare 500.
     */
    private static OncePerRequestFilter tokenCheckUnavailable(JsonMapper json) {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                try {
                    chain.doFilter(request, response);
                } catch (AccountCheckUnavailableException e) {
                    logger.error("Token refused: the account could not be checked", e);
                    unavailable(response, json, "The account could not be checked. Try again in a few seconds.");
                } catch (AuthenticationServiceException e) {
                    logger.error("Token refused: it could not be checked against the keys of Keycloak", e);
                    unavailable(response, json, "The access token could not be checked. Try again in a few seconds.");
                }
            }
        };
    }

    private static void unavailable(HttpServletResponse response, JsonMapper json, String detail) throws IOException {
        response.setHeader("Retry-After", "5");
        writeProblem(response, json, HttpStatus.SERVICE_UNAVAILABLE, detail);
    }

    /**
     * Without the accounts (web slice tests that send no real token), a token gives no role. The
     * application always has {@link AccountRolesConverter}.
     */
    private static Converter<Jwt, ? extends AbstractAuthenticationToken> rolesOf(
            ObjectProvider<AccountRolesConverter> accountRoles) {
        AccountRolesConverter converter = accountRoles.getIfAvailable();
        if (converter != null) {
            return converter::convert;
        }
        JwtAuthenticationConverter noRoles = new JwtAuthenticationConverter();
        noRoles.setJwtGrantedAuthoritiesConverter(token -> List.of());
        return noRoles;
    }

    /**
     * Checks each token against the public keys of the Keycloak realm, fetched from Keycloak the
     * first time a token arrives (so the backend starts even while Keycloak is still starting),
     * then the checks of {@link #tokenValidator}. Fetching the keys has the timeouts of
     * {@link KeycloakHttp} (3 s to connect, 10 s for the answer) instead of the decoder's default
     * 30 s and 30 s, so while Keycloak is down a request gets 503 quickly.
     */
    @Bean
    JwtDecoder jwtDecoder(KeycloakProperties keycloak, List<OAuth2TokenValidator<Jwt>> extraValidators) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(keycloak.jwkSetUri())
                .restOperations(new RestTemplate(KeycloakHttp.requestFactory()))
                .build();
        decoder.setJwtValidator(tokenValidator(keycloak, extraValidators));
        return decoder;
    }

    /**
     * A token is accepted only if it has not expired, it was issued by the realm ({@code iss}) and
     * for the backend's own client ({@code azp}), so a token that another client of the realm got
     * for itself is refused; Keycloak must have verified the email ({@code email_verified}), since
     * the email is how the platform finds the account; then every other validator bean runs, such as
     * {@link ActiveAccountTokenValidator} (none in a web slice test).
     */
    static OAuth2TokenValidator<Jwt> tokenValidator(
            KeycloakProperties keycloak, List<OAuth2TokenValidator<Jwt>> extraValidators) {
        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
        validators.add(JwtValidators.createDefaultWithIssuer(keycloak.issuer()));
        validators.add(new JwtClaimValidator<String>(TokenClaims.AUTHORIZED_PARTY, keycloak.clientId()::equals));
        validators.add(new JwtClaimValidator<Boolean>(TokenClaims.EMAIL_VERIFIED, Boolean.TRUE::equals));
        validators.addAll(extraValidators);
        return new DelegatingOAuth2TokenValidator<>(validators);
    }

    private static void writeProblem(HttpServletResponse response, JsonMapper json, HttpStatus status, String detail)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), ProblemDetail.forStatusAndDetail(status, detail));
    }
}
