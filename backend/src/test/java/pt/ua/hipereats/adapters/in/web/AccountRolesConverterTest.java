package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import pt.ua.hipereats.domain.account.Role;

/** The role of a request comes from the platform's account, never from Keycloak (HE-195). */
class AccountRolesConverterTest {

    /** Rita is a courier on the platform; nobody else has an account. */
    private final AccountRolesConverter converter = new AccountRolesConverter(
            email -> email.equals("rita@example.test") ? Optional.of(Role.COURIER) : Optional.empty());

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("518ab527-6b7e-4fe0-87fe-a9f516d6471c")
                .issuedAt(Instant.parse("2026-11-30T10:00:00Z"));
    }

    @Test
    @Requirement("HE-28")
    void whenTheEmailHasAnAccount_thenTheRequestGetsTheRoleOfTheAccount() {
        // Keycloak's own realm roles are in the token too: they are ignored.
        Jwt jwt = token().claim("email", "Rita@Example.test")
                .claim("realm_access", Map.of("roles", List.of("ADMIN")))
                .build();

        AbstractAuthenticationToken authentication = converter.convert(jwt);

        assertThat(authentication.getName()).isEqualTo("rita@example.test");
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_COURIER");
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenHasNoEmailClaim_thenTheUsernameIsUsed() {
        Jwt jwt = token().claim("preferred_username", "rita@example.test").build();

        assertThat(converter.convert(jwt).getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_COURIER");
    }

    @Test
    @Requirement("HE-28")
    void whenTheEmailHasNoAccount_thenTheRequestGetsNoRole() {
        Jwt jwt = token().claim("email", "stranger@example.test").build();

        assertThat(converter.convert(jwt).getAuthorities()).isEmpty();
    }

    @Test
    @Requirement("HE-36")
    void whenTheDatabaseIsDown_thenTheAccountCheckIsUnavailable() {
        AccountRolesConverter withDatabaseDown = new AccountRolesConverter(email -> {
            throw new DataAccessResourceFailureException("Connection refused");
        });
        Jwt jwt = token().claim("email", "rita@example.test").build();

        assertThatThrownBy(() -> withDatabaseDown.convert(jwt))
                .isInstanceOf(AccountCheckUnavailableException.class)
                .hasCauseInstanceOf(DataAccessResourceFailureException.class);
    }
}
