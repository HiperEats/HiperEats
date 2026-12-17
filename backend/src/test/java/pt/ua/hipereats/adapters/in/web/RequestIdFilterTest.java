package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.net.SocketException;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The ID of each request, and the log line that explains an unexpected 500 (HE-1427). */
class RequestIdFilterTest {

    private static final String HEADER = "X-Request-Id";
    private static final FilterChain FAILS = (request, response) -> {
        throw new ServletException("Request processing failed", new IllegalStateException("broken on purpose"));
    };

    private final JsonMapper json = JsonMapper.builder()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
            .build();
    private final RequestIdFilter filter = new RequestIdFilter(json);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/stores");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Logger logger = (Logger) LoggerFactory.getLogger(RequestIdFilter.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void readTheLogs() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void stopReadingTheLogs() {
        logger.detachAppender(logs);
    }

    @Test
    void whenARequestIsAnswered_thenItsIdIsInTheResponseAndInItsLogLines() throws Exception {
        AtomicReference<String> idWhileAnswering = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> idWhileAnswering.set(MDC.get("requestId")));

        assertThat(response.getHeader(HEADER)).isNotBlank().isEqualTo(idWhileAnswering.get());
    }

    @Test
    void whenTheRequestEnds_thenItsIdDoesNotStayOnTheThread() throws Exception {
        filter.doFilter(request, response, FAILS);

        assertThat(MDC.get("requestId")).isNull();
    }

    /** The caller does not choose the ID: it could repeat one, or write text of its own in the logs. */
    @Test
    void whenTheCallerSendsAnId_thenItIsNotUsed() throws Exception {
        request.addHeader(HEADER, "chosen-by-the-caller");

        filter.doFilter(request, response, (req, res) -> {});

        assertThat(response.getHeader(HEADER)).isNotBlank().isNotEqualTo("chosen-by-the-caller");
    }

    @Test
    void whenARequestFailsUnexpectedly_thenTheAnswerIsAProblemWithTheRequestIdAndNoInternalDetail() throws Exception {
        filter.doFilter(request, response, FAILS);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        JsonNode problem = json.readTree(response.getContentAsString());
        assertThat(problem.get("status").asInt()).isEqualTo(500);
        assertThat(problem.get("requestId").asString()).isEqualTo(response.getHeader(HEADER));
        assertThat(response.getContentAsString()).doesNotContain("broken on purpose");
    }

    @Test
    void whenARequestFailsUnexpectedly_thenOneErrorHasItsMethodPathIdAndStackTrace() throws Exception {
        request.setQueryString("email=rita@example.test");

        filter.doFilter(request, response, FAILS);

        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage())
                    .contains("GET /api/v1/stores")
                    .doesNotContain("rita@example.test");
            assertThat(event.getMDCPropertyMap()).containsEntry("requestId", response.getHeader(HEADER));
            assertThat(event.getThrowableProxy().getCause().getMessage()).isEqualTo("broken on purpose");
        });
    }

    /** Part of another answer is already on its way: it cannot become a 500, but its cause is logged. */
    @Test
    void whenItFailsAfterTheAnswerStarted_thenTheErrorIsLoggedAndGoesOn() {
        FilterChain failsHalfway = (req, res) -> {
            res.flushBuffer();
            throw new IOException("connection lost");
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, failsHalfway))
                .isInstanceOf(IOException.class)
                .hasMessage("connection lost");
        assertThat(logs.list).hasSize(1);
    }

    /** A browser that closes the page is not an error of the backend: it must not be among the 500s in Grafana. */
    @Test
    void whenTheClientLeavesDuringTheAnswer_thenItIsNotLoggedAsAnError() throws Exception {
        FilterChain clientLeaves = (req, res) -> {
            res.flushBuffer();
            throw new ServletException(
                    "Request processing failed", new ClientAbortException(new IOException("Broken pipe")));
        };

        filter.doFilter(request, response, clientLeaves);

        assertThat(logs.list).extracting(ILoggingEvent::getLevel).doesNotContain(Level.ERROR, Level.WARN);
    }

    /** The database can lose its connection with the same message: that is an error of the backend. */
    @Test
    void whenTheConnectionToAnotherServiceBreaks_thenItIsLoggedAsAnError() throws Exception {
        filter.doFilter(request, response, (req, res) -> {
            throw new ServletException("Request processing failed", new SocketException("Connection reset"));
        });

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(logs.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.ERROR);
    }
}
