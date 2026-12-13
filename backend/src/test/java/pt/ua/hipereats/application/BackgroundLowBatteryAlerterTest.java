package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.hipereats.application.port.in.LowBatteryAlertUseCase;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;

/** Low batteries are handled away from the thread that receives the telemetry of the whole fleet (HE-199). */
class BackgroundLowBatteryAlerterTest {

    private static final Instant T0 = Instant.parse("2026-12-13T19:00:00Z");
    private static final LowBatteryRule RULE = new LowBatteryRule(15);

    private final BlockingQueue<String> handled = new LinkedBlockingQueue<>();
    private final CountDownLatch started = new CountDownLatch(1);
    private final CountDownLatch databaseAnswers = new CountDownLatch(1);

    /** The handling of AV-01 waits for the database; the one of AV-BAD fails. */
    private final BackgroundLowBatteryAlerter alerter = new BackgroundLowBatteryAlerter(
            (scooter, battery, at) -> {
                if (scooter.equals("AV-01")) {
                    started.countDown();
                    await(databaseAnswers);
                }
                if (scooter.equals("AV-BAD")) {
                    throw new IllegalStateException("database down");
                }
                handled.add(scooter + " " + battery + " " + at);
            },
            RULE,
            Clock.systemUTC(),
            Duration.ZERO);

    /** A clock that only moves when the test moves it. */
    private static final class MovableClock extends Clock {
        private Instant now = T0;

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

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
        alerter.stop();
    }

    private String nextHandled() throws InterruptedException {
        return handled.poll(5, TimeUnit.SECONDS);
    }

    @Test
    @Requirement("HE-199")
    void whenTheAlertWaitsForTheDatabase_thenTheCallerDoesNot() {
        CompletableFuture<Void> caller = CompletableFuture.runAsync(() -> alerter.alert("AV-01", 15, T0));

        assertThat(caller).succeedsWithin(2, TimeUnit.SECONDS);
        assertThat(handled).isEmpty();
    }

    @Test
    @Requirement("HE-199")
    void whenTheBatteryIsAboveTheAlertLevel_thenNothingIsHandled() throws Exception {
        alerter.alert("AV-02", 16, T0);
        alerter.alert("AV-03", 15, T0);

        assertThat(nextHandled()).isEqualTo("AV-03 15 2026-12-13T19:00:00Z");
        assertThat(handled).isEmpty();
    }

    @Test
    @Requirement("HE-199")
    void whenAScooterRepeatsALowBatteryStillWaiting_thenOnlyTheFirstIsHandled() throws Exception {
        CompletableFuture.runAsync(() -> {
            alerter.alert("AV-01", 15, T0);
            alerter.alert("AV-02", 14, T0);
            alerter.alert("AV-02", 13, T0.plusSeconds(5));
            alerter.alert("AV-03", 10, T0);
        });
        await(started);
        // Give the readings time to queue up behind AV-01.
        Thread.sleep(200);
        databaseAnswers.countDown();

        assertThat(List.of(nextHandled(), nextHandled(), nextHandled()))
                .containsExactly(
                        "AV-01 15 2026-12-13T19:00:00Z",
                        "AV-02 14 2026-12-13T19:00:00Z",
                        "AV-03 10 2026-12-13T19:00:00Z");
        assertThat(nextHandledSoon()).isNull();
    }

    private String nextHandledSoon() throws InterruptedException {
        return handled.poll(200, TimeUnit.MILLISECONDS);
    }

    @Test
    @Requirement("HE-199")
    void whenTheHandlingOfALowBatteryFails_thenTheNextOneIsStillHandled() throws Exception {
        CompletableFuture<Void> caller = CompletableFuture.runAsync(() -> {
            alerter.alert("AV-BAD", 10, T0);
            alerter.alert("AV-02", 10, T0);
        });

        assertThat(caller).succeedsWithin(2, TimeUnit.SECONDS);
        assertThat(nextHandled()).isEqualTo("AV-02 10 2026-12-13T19:00:00Z");
    }

    @Test
    @Requirement("HE-199")
    void whenAScooterWasJustHandled_thenItsLowReadingsAreDroppedFor30Seconds() throws Exception {
        MovableClock clock = new MovableClock();
        BackgroundLowBatteryAlerter quiet = new BackgroundLowBatteryAlerter(
                (scooter, battery, at) -> handled.add(scooter + " " + battery + " " + at),
                RULE,
                clock,
                Duration.ofSeconds(30));
        quiet.alert("AV-02", 15, T0);
        assertThat(nextHandled()).isEqualTo("AV-02 15 2026-12-13T19:00:00Z");

        clock.advance(Duration.ofSeconds(29));
        quiet.alert("AV-02", 14, T0.plusSeconds(29));
        quiet.alert("AV-03", 14, T0.plusSeconds(29));
        assertThat(nextHandled()).isEqualTo("AV-03 14 2026-12-13T19:00:29Z");

        clock.advance(Duration.ofSeconds(1));
        quiet.alert("AV-02", 13, T0.plusSeconds(30));

        assertThat(nextHandled()).isEqualTo("AV-02 13 2026-12-13T19:00:30Z");
        assertThat(nextHandledSoon()).isNull();
        quiet.stop();
    }

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withBean("lowBatteryAlertService", LowBatteryAlertUseCase.class, () -> (scooter, battery, at) -> {})
            .withBean(LowBatteryRule.class, () -> RULE)
            .withBean(Clock.class, Clock::systemUTC)
            .withUserConfiguration(BackgroundLowBatteryAlerter.class);

    @Test
    @Requirement("HE-199")
    void whenTheBackendStarts_thenLowBatteriesAreHandledInTheBackground() {
        context.run(running -> assertThat(running.getBean(LowBatteryAlertUseCase.class))
                .isInstanceOf(BackgroundLowBatteryAlerter.class));
    }

    @Test
    @Requirement("HE-199")
    void whenTheBackgroundIsTurnedOff_thenLowBatteriesAreHandledByTheCaller() {
        context.withPropertyValues("hipereats.telemetry.low-battery-alerts-in-background=false")
                .run(running -> assertThat(running.getBean(LowBatteryAlertUseCase.class))
                        .isNotInstanceOf(BackgroundLowBatteryAlerter.class));
    }
}
