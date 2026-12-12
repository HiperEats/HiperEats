package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.hipereats.application.port.in.ReportFaultUseCase;

/** Faults are handled away from the thread that receives the telemetry of the whole fleet (HE-197). */
class BackgroundFaultReporterTest {

    private static final Instant T0 = Instant.parse("2026-12-10T19:00:00Z");
    private static final String BRAKE = "BRAKE_FAULT";
    private static final String MOTOR = "MOTOR_FAULT";

    private final BlockingQueue<String> handled = new LinkedBlockingQueue<>();
    private final CountDownLatch started = new CountDownLatch(1);
    private final CountDownLatch databaseAnswers = new CountDownLatch(1);

    /** The handling of AV-01 waits for the database; the one of AV-BAD fails. */
    private final BackgroundFaultReporter reporter = new BackgroundFaultReporter((scooter, fault, at) -> {
        if (scooter.equals("AV-01")) {
            started.countDown();
            await(databaseAnswers);
        }
        if (scooter.equals("AV-BAD")) {
            throw new IllegalStateException("database down");
        }
        handled.add(scooter + " " + fault + " " + at);
    });

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterEach
    void stop() {
        databaseAnswers.countDown();
        reporter.stop();
    }

    private String nextHandled() throws InterruptedException {
        return handled.poll(5, TimeUnit.SECONDS);
    }

    @Test
    @Requirement("HE-197")
    void whenTheHandlingOfAFaultWaits_thenTheCallerDoesNot() {
        CompletableFuture<Void> caller = CompletableFuture.runAsync(() -> reporter.report("AV-01", BRAKE, T0));

        assertThat(caller).succeedsWithin(2, TimeUnit.SECONDS);
        assertThat(handled).isEmpty();
    }

    @Test
    @Requirement("HE-197")
    void whenAScooterRepeatsAFaultThatIsStillWaiting_thenOnlyTheLatestIsHandled() throws Exception {
        CompletableFuture.runAsync(() -> {
            reporter.report("AV-01", BRAKE, T0);
            reporter.report("AV-02", BRAKE, T0);
            reporter.report("AV-02", BRAKE, T0.plusSeconds(5));
            reporter.report("AV-02", MOTOR, T0.plusSeconds(10));
            reporter.report("AV-03", BRAKE, T0);
        });
        await(started);
        // Give the reports time to queue up behind AV-01.
        Thread.sleep(200);
        databaseAnswers.countDown();

        assertThat(List.of(nextHandled(), nextHandled(), nextHandled()))
                .containsExactly(
                        "AV-01 BRAKE_FAULT 2026-12-10T19:00:00Z",
                        "AV-02 MOTOR_FAULT 2026-12-10T19:00:10Z",
                        "AV-03 BRAKE_FAULT 2026-12-10T19:00:00Z");
    }

    @Test
    @Requirement("HE-197")
    void whenTheHandlingOfAFaultFails_thenTheNextOneIsStillHandled() throws Exception {
        CompletableFuture<Void> caller = CompletableFuture.runAsync(() -> {
            reporter.report("AV-BAD", BRAKE, T0);
            reporter.report("AV-02", BRAKE, T0);
        });

        assertThat(caller).succeedsWithin(2, TimeUnit.SECONDS);
        assertThat(nextHandled()).isEqualTo("AV-02 BRAKE_FAULT 2026-12-10T19:00:00Z");
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a fault reported only once is not lost when it cannot be stored the first time")
    void whenTheHandlingOfAFaultFails_thenItIsTriedAgainWithoutAnotherReading() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        BackgroundFaultReporter retrying = new BackgroundFaultReporter(
                (scooter, fault, at) -> {
                    if (attempts.incrementAndGet() == 1) {
                        throw new IllegalStateException("database down");
                    }
                    handled.add(scooter + " " + fault + " " + at);
                },
                Duration.ofMillis(20));

        retrying.report("AV-02", BRAKE, T0);

        assertThat(nextHandled()).isEqualTo("AV-02 BRAKE_FAULT 2026-12-10T19:00:00Z");
        retrying.stop();
    }

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withBean("reportFaultService", ReportFaultUseCase.class, () -> (scooter, fault, at) -> {})
            .withUserConfiguration(BackgroundFaultReporter.class);

    @Test
    @Requirement("HE-197")
    void whenTheBackendStarts_thenFaultsAreHandledInTheBackground() {
        context.run(started ->
                assertThat(started.getBean(ReportFaultUseCase.class)).isInstanceOf(BackgroundFaultReporter.class));
    }

    @Test
    @Requirement("HE-197")
    void whenTheBackgroundIsTurnedOff_thenFaultsAreHandledByTheCaller() {
        context.withPropertyValues("hipereats.telemetry.faults-in-background=false")
                .run(started -> assertThat(started.getBean(ReportFaultUseCase.class))
                        .isNotInstanceOf(BackgroundFaultReporter.class));
    }
}
