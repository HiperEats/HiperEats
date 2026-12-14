package pt.ua.hipereats;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;

/**
 * The one configuration of every test that starts the whole application: the backend on a random
 * port, a {@code RestTestClient} pointing at it, a real PostgreSQL 18 and a real Keycloak (HE-195)
 * in Testcontainers, {@link TestAccounts} to arrange accounts in both, and {@link TestClock} as
 * the platform clock, so that a scenario can set the time of day, and
 * {@link RecordingScooterCommandSender} in place of the MQTT commands to the scooters, and
 * {@link FakePlatformMetrics} in place of Prometheus (HE-485). The metrics
 * are exported as in production ({@code @AutoConfigureMetrics}; Spring Boot turns that off in tests).
 *
 * <p>Use it on every {@code *IT} class and on the Cucumber context configuration. Because they all
 * have the same configuration, Spring starts one application context and one PostgreSQL container
 * and one Keycloak container for the whole {@code ./mvnw verify} run and reuses them.
 *
 * <p>The reservation expiry job is off here (HE-33): it would run every minute on the shared test clock
 * and expire the reservations that a scenario is checking. The scenarios expire them through the use case.
 * The resend job of the unlock commands (HE-196) is off for the same reason: the scenarios resend through
 * the use case.
 *
 * <p>The faults (HE-197) and the low-battery alerts (HE-199) of the telemetry are handled when the
 * reading is recorded, not in the background, so that a test can check the result right away.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "hipereats.reservations.expiry-job.enabled=false",
            "hipereats.unlock.resend-job.enabled=false",
            "hipereats.telemetry.faults-in-background=false",
            "hipereats.telemetry.low-battery-alerts-in-background=false"
        })
@AutoConfigureRestTestClient
@AutoConfigureMetrics
@Import({
    PostgresTestcontainersConfiguration.class,
    KeycloakTestcontainersConfiguration.class,
    TestAccounts.class,
    TestClockConfiguration.class,
    ScooterCommandsTestConfiguration.class,
    PaymentsTestConfiguration.class,
    PlatformMetricsTestConfiguration.class
})
public @interface IntegrationTest {}
