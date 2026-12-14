package pt.ua.hipereats.adapters.out.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The unlock command is sent in the background and retried while the broker fails (HE-32, BR12). */
@Requirement("HE-32")
class MqttScooterCommandSenderTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T19:40:00Z"), ZoneOffset.UTC);

    private MqttScooterCommandSender sender;

    @AfterEach
    void close() {
        sender.close();
    }

    @Test
    void whenTheBrokerIsSlow_thenUnlockReturnsAtOnce() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        sender = new MqttScooterCommandSender(
                CLOCK,
                (topic, payload) -> {
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                },
                Duration.ofMillis(10));

        long start = System.nanoTime();
        sender.unlock("AV-01", "cmd-1", CLOCK.instant());

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(500));
        release.countDown();
    }

    @Test
    @DisplayName("BR12: an unlock that fails to publish is sent again, with the same commandId")
    void whenPublishingFails_thenTheSameCommandIsRetriedUntilItIsSent() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        List<String> sent = new CopyOnWriteArrayList<>();
        CountDownLatch delivered = new CountDownLatch(1);
        sender = new MqttScooterCommandSender(
                CLOCK,
                (topic, payload) -> {
                    sent.add(new String(payload, StandardCharsets.UTF_8));
                    if (calls.incrementAndGet() < 3) {
                        throw new MqttException(MqttException.REASON_CODE_SERVER_CONNECT_ERROR);
                    }
                    delivered.countDown();
                },
                Duration.ofMillis(10));

        sender.unlock("AV-01", "cmd-1", CLOCK.instant());

        assertThat(delivered.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(sent).hasSize(3).containsOnly(sent.get(0));
    }

    @Test
    void whenPublishingAlwaysFails_thenItStopsAfterTheLastAttempt() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        sender = new MqttScooterCommandSender(
                CLOCK,
                (topic, payload) -> {
                    calls.incrementAndGet();
                    throw new MqttException(MqttException.REASON_CODE_SERVER_CONNECT_ERROR);
                },
                Duration.ofMillis(1));

        sender.unlock("AV-01", "cmd-1", CLOCK.instant());

        long deadline = System.currentTimeMillis() + 5_000;
        while (calls.get() < MqttScooterCommandSender.MAX_ATTEMPTS && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        Thread.sleep(100);
        assertThat(calls.get()).isEqualTo(MqttScooterCommandSender.MAX_ATTEMPTS);
    }

    @Test
    void whenRetrying_thenTheWaitDoublesUpToTheMaximum() {
        sender = new MqttScooterCommandSender(CLOCK, (topic, payload) -> {}, Duration.ofMillis(100));

        assertThat(sender.backoff(1)).isEqualTo(Duration.ofMillis(100));
        assertThat(sender.backoff(2)).isEqualTo(Duration.ofMillis(200));
        assertThat(sender.backoff(4)).isEqualTo(Duration.ofMillis(800));
        assertThat(sender.backoff(9)).isEqualTo(Duration.ofMillis(800));
    }

    @Test
    void whenClosed_thenNoCommandIsSent() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        sender = new MqttScooterCommandSender(CLOCK, (topic, payload) -> calls.incrementAndGet(), Duration.ofMillis(1));
        sender.close();

        sender.unlock("AV-01", "cmd-1", CLOCK.instant());

        Thread.sleep(50);
        assertThat(calls.get()).isZero();
    }
}
