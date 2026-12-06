package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pt.ua.hipereats.application.IdentityProviderUnavailableException;
import pt.ua.hipereats.application.InvalidCredentialsException;
import pt.ua.hipereats.application.port.in.LogInUseCase;
import pt.ua.hipereats.application.port.in.Session;
import pt.ua.hipereats.domain.account.Role;

/**
 * Logging in through {@code POST /api/v1/sessions} (HE-28, HE-195), with the use case mocked; the
 * real Keycloak is tested in {@code AuthenticationIT}.
 */
@WebMvcTest(SessionController.class)
@Import({SecurityConfiguration.class, SessionControllerTest.FixedClock.class})
class SessionControllerTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneId.of("Europe/Lisbon"));
        }
    }

    @Autowired
    private MockMvcTester mvc;

    /** Replaces the decoder that would fetch the keys of a real Keycloak. */
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private LogInUseCase logIn;

    private MvcTestResult logInAs(String email, String password) {
        return mvc.post()
                .uri("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}")
                .exchange();
    }

    @Test
    @Requirement("HE-28")
    void whenThePasswordIsRight_thenTheTokenAndTheRoleAreReturned() {
        given(logIn.logIn("sofia@example.test", "Secret-123"))
                .willReturn(new Session(
                        "access-token", Instant.parse("2026-12-01T18:00:00Z"), "sofia@example.test", Role.ADMIN));

        MvcTestResult result = logInAs("sofia@example.test", "Secret-123");

        assertThat(result)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.accessToken")
                .isEqualTo("access-token");
        assertThat(result).bodyJson().extractingPath("$.role").isEqualTo("ADMIN");
        assertThat(result).bodyJson().extractingPath("$.expiresAt").isEqualTo("2026-12-01T18:00:00Z");
    }

    @Test
    @Requirement("HE-28")
    void whenThePasswordIsWrong_thenUnauthorizedWithAProblemDetail() {
        given(logIn.logIn("sofia@example.test", "wrong")).willThrow(new InvalidCredentialsException());

        assertThat(logInAs("sofia@example.test", "wrong"))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-28")
    void whenKeycloakIsDownOrRefusesTheBackend_thenServiceUnavailableWithAProblemDetail() {
        given(logIn.logIn("sofia@example.test", "Secret-123"))
                .willThrow(new IdentityProviderUnavailableException("Keycloak could not be reached"));

        MvcTestResult result = logInAs("sofia@example.test", "Secret-123");

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(503);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("Logging in is not available right now. Try again in a few seconds.");
    }
}
