package pt.ua.hipereats.adapters.in.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.apache.catalina.connector.ClientAbortException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gives every request an ID (HE-1427), in the header {@value #HEADER} of the response and in every log line written
 * while it is answered, so that a 500 leads to its log lines. An exception that nothing else handled ends here: it is
 * logged with the method, the path and the stack trace, and the answer is a 500 like the other errors of the API.
 *
 * <p>The ID is always a new one, never one sent by the caller. The query string is not logged: it can have personal
 * data. When the client left before the end of the answer there is nobody to answer, and no error is logged.
 *
 * <p>This is the first filter, outside the one that measures the requests, so the metrics still count the 500.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestIdFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Request-Id";

    /** Name of the ID in the log pattern (application.properties), in logback-loki.xml and in the problem. */
    static final String REQUEST_ID = "requestId";

    private final JsonMapper json;

    RequestIdFilter(JsonMapper json) {
        this.json = json;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = UUID.randomUUID().toString();
        response.setHeader(HEADER, id);
        try (MDC.MDCCloseable ignored = MDC.putCloseable(REQUEST_ID, id)) {
            answer(request, response, chain, id);
        }
    }

    private void answer(HttpServletRequest request, HttpServletResponse response, FilterChain chain, String id)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (Exception e) {
            if (clientLeft(e)) {
                logger.info("The client left during " + request.getMethod() + " " + request.getRequestURI());
                return;
            }
            logger.error("Unexpected error in " + request.getMethod() + " " + request.getRequestURI(), e);
            if (response.isCommitted()) {
                throw e;
            }
            writeProblem(response, id);
        }
    }

    /**
     * Whether the answer could not be written because the client closed the connection, which is not an error of the
     * backend. Only Tomcat's own exception says so: a "connection reset" can also come from the database.
     */
    static boolean clientLeft(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ClientAbortException) {
                return true;
            }
        }
        return false;
    }

    private void writeProblem(HttpServletResponse response, String id) throws IOException {
        response.resetBuffer();
        response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side. Try again in a few seconds.");
        problem.setProperty(REQUEST_ID, id);
        json.writeValue(response.getOutputStream(), problem);
    }
}
