package pt.ua.hipereats.adapters.in.web;

import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.AccountRoleQuery;
import pt.ua.hipereats.domain.account.Role;

/**
 * Turns a valid Keycloak token into the authenticated user of a request (HE-195). Keycloak only
 * says who the person is; the role comes from the platform's own account with the token's email
 * (for example COURIER becomes the authority ROLE_COURIER, checked by {@code @PreAuthorize}). The
 * roles Keycloak puts in the token are ignored.
 *
 * <p>An email with no account gets no role at all, so every endpoint answers 403; the token itself
 * is already refused before, by {@link ActiveAccountTokenValidator}. When the database is down,
 * the request fails with {@link AccountCheckUnavailableException} (503), as in that validator.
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
        Optional<Role> role;
        try {
            role = roles.roleOf(email);
        } catch (DataAccessException e) {
            throw new AccountCheckUnavailableException(e);
        }
        List<GrantedAuthority> authorities = role.<GrantedAuthority>map(
                        r -> new SimpleGrantedAuthority("ROLE_" + r.name()))
                .map(List::of)
                .orElse(List.of());
        return new JwtAuthenticationToken(token, authorities, email);
    }
}
