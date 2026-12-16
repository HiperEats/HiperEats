package pt.ua.hipereats.application;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.PublicFeedQuery;
import pt.ua.hipereats.application.port.in.PublicStation;
import pt.ua.hipereats.application.port.out.PublicFeedRepository;
import pt.ua.hipereats.application.port.out.PublicFeedRepository.LocatedStore;
import pt.ua.hipereats.application.port.out.PublicFeedRepository.ScooterCount;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * The stations of the public GBFS feed (HE-873): the stores that have a position, with their scooters. The feed
 * needs no token, so it reads every station in one query; the battery and the time of the last report of each
 * scooter come from its latest telemetry.
 */
@Service
public class PublicFeedService implements PublicFeedQuery {

    private final PublicFeedRepository feed;
    private final TelemetryRepository telemetry;

    public PublicFeedService(PublicFeedRepository feed, TelemetryRepository telemetry) {
        this.feed = feed;
        this.telemetry = telemetry;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PublicStation> stations() {
        return feed.locatedStoresWithTheirScooters().stream()
                .map(this::stationOf)
                .toList();
    }

    /**
     * Only an available scooter with a usable battery can be reserved: without a reading, or with 0 %, BR1
     * refuses it for every delivery. One in maintenance or not yet activated is disabled.
     */
    private PublicStation stationOf(LocatedStore located) {
        Map<ScooterType, Integer> available = new EnumMap<>(ScooterType.class);
        for (ScooterType type : ScooterType.values()) {
            available.put(type, 0);
        }
        int disabled = 0;
        Instant lastReported = null;
        for (ScooterCount count : located.scooters()) {
            int usable = 0;
            for (String code : count.codes()) {
                Optional<TelemetryReading> reading = telemetry.findLatest(code);
                if (reading.isPresent()) {
                    Instant reported = reading.get().timestamp().toInstant();
                    if (lastReported == null || reported.isAfter(lastReported)) {
                        lastReported = reported;
                    }
                    if (reading.get().batteryPercent() > 0) {
                        usable++;
                    }
                }
            }
            if (count.state() == ScooterState.AVAILABLE) {
                available.merge(count.type(), usable, Integer::sum);
            } else if (count.state() == ScooterState.MAINTENANCE || count.state() == ScooterState.INACTIVE) {
                disabled += count.count();
            }
        }
        RegisteredStore store = located.store();
        return new PublicStation(
                store.id(), store.name(), store.position(), store.fleetCapacity(), available, disabled, lastReported);
    }
}
