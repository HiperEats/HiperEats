package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.application.port.in.ScooterTelemetryQuery;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UseDistanceRepository;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Keeps the latest telemetry of each scooter, and the distance each use covers (HE-198, BR10).
 *
 * <p>Telemetry can arrive late or twice (Product Specification, 4.1), so a reading that is not
 * newer than the one already kept is ignored: an old reading never overwrites a newer state.
 *
 * <p>A reading dated too far in the future is also ignored. Otherwise one wrong clock would make
 * every later reading of that scooter look stale, and its state would stop updating.
 *
 * <p>The distance between two consecutive readings counts for the use in progress when both were
 * received during it: the scooter is in use now, and the earlier reading is from after the start of
 * the use. Readings of a scooter that is not in use add nothing.
 */
@Service
public class TelemetryService implements RecordTelemetryUseCase, ScooterTelemetryQuery {

    private static final Logger log = LoggerFactory.getLogger(TelemetryService.class);

    private final TelemetryRepository repository;
    private final BookingRepository bookings;
    private final UseDistanceRepository distances;
    private final Clock clock;
    private final Duration maxFutureSkew;

    /**
     * @param maxFutureSkew how far ahead of the platform clock a reading may be dated (the two clocks
     *                      are never exactly in sync)
     */
    public TelemetryService(
            TelemetryRepository repository,
            BookingRepository bookings,
            UseDistanceRepository distances,
            Clock clock,
            @Value("${hipereats.telemetry.max-future-skew:30s}") Duration maxFutureSkew) {
        this.repository = repository;
        this.bookings = bookings;
        this.distances = distances;
        this.clock = clock;
        this.maxFutureSkew = maxFutureSkew;
    }

    @Override
    public synchronized Result record(TelemetryReading reading) {
        var latestAccepted = clock.instant().plus(maxFutureSkew);
        if (reading.timestamp().toInstant().isAfter(latestAccepted)) {
            log.warn("Reading of {} dated in the future ({}) ignored", reading.scooterCode(), reading.timestamp());
            return Result.IGNORED_FUTURE;
        }
        Optional<TelemetryReading> latest = repository.findLatest(reading.scooterCode());
        if (latest.isPresent() && !reading.isNewerThan(latest.get())) {
            log.debug("Stale reading of {} at {} ignored", reading.scooterCode(), reading.timestamp());
            return Result.IGNORED_STALE;
        }
        repository.saveLatest(reading);
        latest.ifPresent(previous -> addDistanceOfUse(previous, reading));
        return Result.RECORDED;
    }

    @Override
    public Optional<TelemetryReading> latestFor(String scooterCode) {
        return repository.findLatest(scooterCode);
    }

    /** Adds the distance between the two readings to the use in progress, if both fall within it (BR10). */
    private void addDistanceOfUse(TelemetryReading previous, TelemetryReading reading) {
        bookings.findInUseByScooter(reading.scooterCode())
                .filter(use -> !previous.timestamp().toInstant().isBefore(use.startedAt()))
                .ifPresent(use -> distances.add(use.id(), kilometres(previous, reading)));
    }

    /** The great-circle distance between two readings, in kilometres to the metre. */
    private static BigDecimal kilometres(TelemetryReading from, TelemetryReading to) {
        double metres = new GeoPosition(from.latitude(), from.longitude())
                .distanceMetersTo(new GeoPosition(to.latitude(), to.longitude()));
        return BigDecimal.valueOf(metres).movePointLeft(3).setScale(3, RoundingMode.HALF_UP);
    }
}
