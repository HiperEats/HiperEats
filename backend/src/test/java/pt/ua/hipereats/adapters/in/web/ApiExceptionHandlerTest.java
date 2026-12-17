package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.IOException;
import java.util.List;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotWritableException;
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
        assertThat(errorsLoggedFor(new IllegalStateException("broken on purpose"), HttpStatus.valueOf(status)))
                .hasSize(errorsLogged)
                .allSatisfy(event ->
                        assertThat(event.getThrowableProxy().getMessage()).isEqualTo("broken on purpose"));
    }

    /** The answer cannot be written because the browser closed the page: not an error of the backend (HE-1427). */
    @Test
    void whenTheAnswerCannotBeWrittenBecauseTheClientLeft_thenNoErrorIsLogged() {
        Exception notWritten = new HttpMessageNotWritableException(
                "Could not write JSON", new ClientAbortException(new IOException("Broken pipe")));

        assertThat(errorsLoggedFor(notWritten, HttpStatus.INTERNAL_SERVER_ERROR))
                .isEmpty();
    }

    private List<ILoggingEvent> errorsLoggedFor(Exception exception, HttpStatus status) {
        Logger logger = (Logger) LoggerFactory.getLogger(ApiExceptionHandler.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        handler.handleExceptionInternal(
                exception, null, new HttpHeaders(), status, new ServletWebRequest(new MockHttpServletRequest()));
        logger.detachAppender(logs);
        return logs.list.stream()
                .filter(event -> event.getLevel() == Level.ERROR)
                .toList();
    }
}
