package pt.ua.hipereats.application;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.LowBatteryAlertUseCase;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;

/**
 * Hands the low batteries to {@link LowBatteryAlertService} on a thread of its own (HE-199), as {@link
 * BackgroundFaultReporter} does with the faults. The telemetry of the whole fleet arrives on one thread,
 * and the alert can wait for the database and for the lock of the scooter: the readings of the other
 * scooters must not wait with it.
 *
 * <p>A battery above the alert level is dropped here, without the database. Each scooter has at most one
 * low reading waiting, the first: the alert keeps the time of the first low reading of the use. A low
 * reading that could not be handled is not tried again: the scooter repeats its battery in every
 * reading, and the next low one has its own turn.
 *
 * <p>Once a scooter was handled, its low readings are dropped for a while (30 s), whether it was in use or
 * not: a scooter left low at its store would otherwise cost a query of the bookings at every reading. The
 * alert of a use can come up to that much later, the same as the 30 s in which My use reads it again.
 * This holds too for a use that starts within the period of a scooter already low (BR1 lets a low scooter
 * be reserved for a short delivery): its alert is not lost, because the scooter repeats its battery in
 * every reading, and the first low reading after the period raises it.
 *
 * <p>The integration tests turn it off, so that the alert is raised when the reading is recorded.
 */
@Service
@Primary
@ConditionalOnProperty(
        name = "hipereats.telemetry.low-battery-alerts-in-background",
        havingValue = "true",
        matchIfMissing = true)
public class BackgroundLowBatteryAlerter implements LowBatteryAlertUseCase {

    private static final Logger log = LoggerFactory.getLogger(BackgroundLowBatteryAlerter.class);

    private record LowReading(int batteryPercent, Instant readAt) {}

    private final LowBatteryAlertUseCase alerts;
    private final LowBatteryRule lowBattery;
    private final Clock clock;
    private final Duration quietPeriod;
    /** The first low reading of each scooter that waits for the worker. */
    private final Map<String, LowReading> waiting = new ConcurrentHashMap<>();
    /** When each scooter was last handled, on the clock of the platform. */
    private final Map<String, Instant> lastHandled = new ConcurrentHashMap<>();

    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("low-battery-alerter").daemon().factory());

    @Autowired
    public BackgroundLowBatteryAlerter(
            @Qualifier("lowBatteryAlertService") LowBatteryAlertUseCase alerts,
            LowBatteryRule lowBattery,
            Clock clock) {
        this(alerts, lowBattery, clock, Duration.ofSeconds(30));
    }

    /** @param quietPeriod how long the low readings of a scooter just handled are dropped */
    BackgroundLowBatteryAlerter(
            LowBatteryAlertUseCase alerts, LowBatteryRule lowBattery, Clock clock, Duration quietPeriod) {
        this.alerts = alerts;
        this.lowBattery = lowBattery;
        this.clock = clock;
        this.quietPeriod = quietPeriod;
    }

    @Override
    public void alert(String scooterCode, int batteryPercent, Instant readAt) {
        if (!lowBattery.isLow(batteryPercent) || isQuiet(scooterCode)) {
            return;
        }
        if (waiting.putIfAbsent(scooterCode, new LowReading(batteryPercent, readAt)) == null) {
            worker.execute(() -> handle(scooterCode));
        }
    }

    private void handle(String scooterCode) {
        // The quiet period starts before the reading is handled, so that a low reading that arrives
        // once it is handled is already dropped.
        lastHandled.put(scooterCode, clock.instant());
        // Removed before it is handled: a low reading from now on has its own turn.
        LowReading reading = waiting.remove(scooterCode);
        try {
            alerts.alert(scooterCode, reading.batteryPercent(), reading.readAt());
        } catch (RuntimeException e) {
            log.error("Low battery of scooter {} could not be handled", scooterCode, e);
        }
    }

    private boolean isQuiet(String scooterCode) {
        Instant handled = lastHandled.get(scooterCode);
        return handled != null && clock.instant().isBefore(handled.plus(quietPeriod));
    }

    /** The low readings still waiting are dropped: the scooters repeat their battery in every reading. */
    @PreDestroy
    public void stop() {
        worker.shutdownNow();
    }
}
