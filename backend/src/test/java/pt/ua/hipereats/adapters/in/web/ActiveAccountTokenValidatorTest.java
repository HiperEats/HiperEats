package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

class ActiveAccountTokenValidatorTest {

    private static final Instant ISSUED_AT = Instant.parse("2026-11-28T10:00:00Z");

    private static Jwt tokenOfRita() {
        return Jwt.withTokenValue("token").header("alg", "HS256")
                .subject("rita@example.test").issuedAt(ISSUED_AT).build();
    }

    @Test
    @Requirement("HE-36")
    void whenTheAccountAcceptsTheToken_thenItIsValid() {
        ActiveAccountTokenValidator validator = new ActiveAccountTokenValidator(
                (email, issuedAt) -> email.equals("rita@example.test") && issuedAt.equals(ISSUED_AT));

        assertThat(validator.validate(tokenOfRita()).hasErrors()).isFalse();
    }

    @Test
    @Requirement("HE-36")
    void whenTheAccountRefusesTheToken_thenItIsAnInvalidToken() {
        ActiveAccountTokenValidator validator = new ActiveAccountTokenValidator((email, issuedAt) -> false);

        OAuth2TokenValidatorResult result = validator.validate(tokenOfRita());

        assertThat(result.getErrors()).extracting(error -> error.getErrorCode())
                .containsExactly(OAuth2ErrorCodes.INVALID_TOKEN);
    }

    @Test
    @Requirement("HE-36")
    void whenTheAccountCannotBeChecked_thenTheTokenIsNeitherAcceptedNorCalledInvalid() {
        ActiveAccountTokenValidator validator = new ActiveAccountTokenValidator((email, issuedAt) -> {
            throw new DataAccessResourceFailureException("Connection refused");
        });

        assertThatThrownBy(() -> validator.validate(tokenOfRita()))
                .isInstanceOf(AccountCheckUnavailableException.class)
                .hasCauseInstanceOf(DataAccessResourceFailureException.class);
    }
}
