package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.PasswordRejectedException;

/**
 * The answers to the refusals of creating an identity in Keycloak (HE-35). No endpoint creates
 * accounts yet, so the handler is tested directly; HE-35 tests them through its controller.
 */
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    @Requirement("HE-35")
    void whenTheEmailIsAlreadyUsed_thenConflict() {
        ProblemDetail problem = handler.emailAlreadyUsed(new EmailAlreadyUsedException("rita@example.test"));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(problem.getDetail()).contains("rita@example.test");
    }

    @Test
    @Requirement("HE-35")
    void whenThePasswordIsRejected_thenBadRequestSayingWhatThePasswordNeeds() {
        ProblemDetail problem =
                handler.passwordRejected(new PasswordRejectedException("invalidPasswordMinLengthMessage"));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problem.getDetail()).contains("at least 8 characters");
    }
}
