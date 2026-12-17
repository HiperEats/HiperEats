package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;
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

    /** Spring MVC answers some 500s itself, without an exception leaving the controller (HE-1427). */
    @ParameterizedTest
    @CsvSource({"500, 1", "503, 1", "400, 0"})
    void whenSpringMvcAnswersAnError_thenItsCauseIsLoggedOnlyForAServerError(int status, int errorsLogged) {
        Logger logger = (Logger) LoggerFactory.getLogger(ApiExceptionHandler.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        Exception cause = new IllegalStateException("broken on purpose");

        handler.handleExceptionInternal(
                cause,
                null,
                new HttpHeaders(),
                HttpStatus.valueOf(status),
                new ServletWebRequest(new MockHttpServletRequest()));
        logger.detachAppender(logs);

        assertThat(logs.list)
                .filteredOn(event -> event.getLevel() == Level.ERROR)
                .hasSize(errorsLogged)
                .allSatisfy(event ->
                        assertThat(event.getThrowableProxy().getMessage()).isEqualTo("broken on purpose"));
    }
}
