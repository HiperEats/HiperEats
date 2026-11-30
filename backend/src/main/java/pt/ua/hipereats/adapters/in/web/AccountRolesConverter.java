package pt.ua.hipereats.adapters.in.web;

import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.AccountRoleQuery;

/**
 * Turns a valid Keycloak token into the authenticated user of a request (HE-195). Keycloak only
 * says who the person is; the role comes from the platform's own account with the token's email
 * (for example COURIER becomes the authority ROLE_COURIER, checked by {@code @PreAuthorize}). The
 * roles Keycloak puts in the token are ignored.
 *
 * <p>An email with no account gets no role at all, so every endpoint answers 403; the token itself
 * is already refused before, by {@link ActiveAccountTokenValidator}.
 *
 * <p>It is not a Spring {@code Converter} bean on purpose: Spring MVC would pick it up as a
 * converter of request parameters, also in the web slice tests.
 */
@Component
public class AccountRolesConverter {

    private final AccountRoleQuery roles;

    public AccountRolesConverter(AccountRoleQuery roles) {
        this.roles = roles;
    }

    public AbstractAuthenticationToken convert(Jwt token) {
        String email = TokenClaims.email(token);
        List<GrantedAuthority> authorities = roles.roleOf(email)
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                .map(List::of)
                .orElse(List.of());
        return new JwtAuthenticationToken(token, authorities, email);
    }
}
