package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the backend sends to Loki (HE-1427, logback-loki.xml), read by an HTTP server in its place. Everyone on the
 * university network can read it in Grafana, so it must have the errors only, with no email and no value of a row.
 */
class LokiAppenderTest {

    private static final String CONFIGURATION = """
            <configuration>
              <include resource="logback-loki.xml"/>
              <root level="INFO"><appender-ref ref="LOKI"/></root>
            </configuration>
            """;

    private final List<String> received = new CopyOnWriteArrayList<>();
    private final LoggerContext context = new LoggerContext();
    private HttpServer loki;
    private Logger logger;

    @BeforeEach
    void startTheServerAndTheAppender() throws Exception {
        loki = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        loki.createContext("/loki/api/v1/push", exchange -> {
            received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        loki.start();

        context.setMDCAdapter(new LogbackMDCAdapter());
        context.putProperty("LOKI_URL", "http://localhost:" + loki.getAddress().getPort());
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);
        configurator.doConfigure(new ByteArrayInputStream(CONFIGURATION.getBytes(StandardCharsets.UTF_8)));
        logger = context.getLogger("pt.ua.hipereats.Example");
    }

    @AfterEach
    void stopTheServer() {
        context.stop();
        loki.stop(0);
    }

    @Test
    void whenAnErrorIsLogged_thenLokiGetsItWithItsRequestIdAndStackTrace() {
        context.getMDCAdapter().put("requestId", "0f8fad5b");

        logger.error("Unexpected error in GET /api/v1/stores", new IllegalStateException("broken on purpose"));

        assertThat(sentToLoki())
                .contains("hipereats-backend")
                .contains("0f8fad5b")
                .contains("Unexpected error in GET /api/v1/stores")
                .contains("java.lang.IllegalStateException: broken on purpose")
                .contains("LokiAppenderTest.whenAnErrorIsLogged");
    }

    @Test
    void whenSomethingBelowAnErrorIsLogged_thenItIsNotSent() {
        logger.warn("only a warning");
        logger.info("only information");
        logger.error("an error");

        assertThat(sentToLoki()).contains("an error").doesNotContain("only a warning", "only information");
    }

    @Test
    void whenAnErrorHasEmails_thenTheyAreHiddenInTheMessageAndInTheStackTrace() {
        logger.error(
                "No account for rita.silva+1@example.test",
                new IllegalStateException(
                        "outer joana@example.test",
                        new IllegalArgumentException("no shift for rui@demo.example.test today")));

        assertThat(sentToLoki())
                .contains("No account for <email>")
                .contains("no shift for <email> today")
                .doesNotContain("example.test");
    }

    /** PostgreSQL writes the values of the row in its errors. */
    @Test
    void whenAnErrorOfTheDatabaseHasTheValuesOfARow_thenTheyAreHiddenAndTheColumnsStay() {
        logger.error(
                "ERROR: duplicate key value\n  Detail: Key (name, address)=(Rita (Silva), Rua Nova 3) already exists.",
                new IllegalStateException("ERROR: null value in column \"role\" of relation \"user_accounts\"\n"
                        + "  Detail: Failing row contains (7, Joana, Rua Direita 1, null)."));

        assertThat(sentToLoki())
                .contains("Key (name, address)=(...) already exists.")
                .contains("null value in column")
                .contains("Failing row contains (...).")
                .doesNotContain("Rita", "Silva", "Rua Nova", "Joana", "Rua Direita");
    }

    /** The backend goes on without Loki: logging an error neither waits for it nor fails. */
    @Test
    void whenLokiIsDown_thenLoggingAnErrorReturnsAtOnce() {
        loki.stop(0);

        assertTimeout(Duration.ofSeconds(1), () -> {
            for (int i = 0; i < 20; i++) {
                logger.error("Unexpected error", new IllegalStateException("broken on purpose"));
            }
        });

        assertThat(received).isEmpty();
    }

    /** With the hundreds of lines of Spring and Tomcat, nobody would find the cause in the panel of Grafana. */
    @Test
    void whenAnErrorHasACause_thenTheCauseComesFirstAndTheLinesOfTheFrameworksAreLeftOut() {
        IllegalStateException cause = new IllegalStateException("the cause");
        cause.setStackTrace(new StackTraceElement[] {
            new StackTraceElement("org.postgresql.jdbc.PgStatement", "execute", "PgStatement.java", 1),
            new StackTraceElement("pt.ua.hipereats.application.FleetService", "listStores", "FleetService.java", 87),
            new StackTraceElement("org.springframework.web.servlet.DispatcherServlet", "doGet", "X.java", 2),
            new StackTraceElement("org.apache.catalina.core.ApplicationFilterChain", "doFilter", "Y.java", 3)
        });

        logger.error("Unexpected error", new RuntimeException("the wrapper", cause));

        assertThat(sentToLoki())
                .containsSubsequence("the cause", "FleetService.java:87", "the wrapper")
                .doesNotContain("PgStatement.java", "DispatcherServlet", "ApplicationFilterChain");
    }

    /** Stopping the appender sends what is still waiting. */
    private String sentToLoki() {
        context.stop();
        return String.join("\n", received);
    }
}
