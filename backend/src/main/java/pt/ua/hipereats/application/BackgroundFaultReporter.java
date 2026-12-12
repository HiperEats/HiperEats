package pt.ua.hipereats.application;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.ReportFaultUseCase;

/**
 * Hands the reported faults to {@link ReportFaultService} on a thread of its own (HE-197). The telemetry
 * of the whole fleet arrives on one thread, and handling a fault can wait for the database: the readings
 * of the other scooters must not wait with it.
 *
 * <p>Each scooter has at most one fault waiting, the latest: it repeats its fault in every reading, so a
 * slow database does not make the queue grow. A fault that could not be handled is tried again, so
 * it is not lost when the scooter reports it only once.
 *
 * <p>The integration tests turn it off, so that a fault is handled when the reading is recorded.
 */
@Service
@Primary
@ConditionalOnProperty(name = "hipereats.telemetry.faults-in-background", havingValue = "true", matchIfMissing = true)
public class BackgroundFaultReporter implements ReportFaultUseCase {

    private static final Logger log = LoggerFactory.getLogger(BackgroundFaultReporter.class);

    private record Fault(String code, Instant reportedAt) {}

    private final ReportFaultUseCase faults;
    private final Duration retryDelay;
    /** The latest fault of each scooter that waits for the worker. */
    private final Map<String, Fault> waiting = new ConcurrentHashMap<>();

    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("fault-reporter").daemon().factory());

    @Autowired
    public BackgroundFaultReporter(@Qualifier("reportFaultService") ReportFaultUseCase faults) {
        this(faults, Duration.ofSeconds(5));
    }

    /** @param retryDelay how long a fault that could not be handled waits before it is tried again */
    BackgroundFaultReporter(ReportFaultUseCase faults, Duration retryDelay) {
        this.faults = faults;
        this.retryDelay = retryDelay;
    }

    @Override
    public void report(String scooterCode, String faultCode, Instant reportedAt) {
        if (waiting.put(scooterCode, new Fault(faultCode, reportedAt)) == null) {
            worker.execute(() -> handle(scooterCode));
        }
    }

    private void handle(String scooterCode) {
        // Removed before it is handled: a fault reported from now on is a new one, with its own turn.
        Fault fault = waiting.remove(scooterCode);
        try {
            faults.report(scooterCode, fault.code(), fault.reportedAt());
        } catch (RuntimeException e) {
            log.error(
                    "Fault {} of scooter {} could not be handled, trying again in {}",
                    fault.code(),
                    scooterCode,
                    retryDelay,
                    e);
            retry(scooterCode, fault);
        }
    }

    /** A newer fault of the scooter, if one arrived meanwhile, already has its turn and replaces this one. */
    private void retry(String scooterCode, Fault fault) {
        if (waiting.putIfAbsent(scooterCode, fault) == null) {
            worker.schedule(() -> handle(scooterCode), retryDelay.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    /** The faults still waiting are dropped: the scooters repeat them when the backend is back. */
    @PreDestroy
    public void stop() {
        worker.shutdownNow();
    }
}
