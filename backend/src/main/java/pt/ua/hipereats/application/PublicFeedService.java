package pt.ua.hipereats.application;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.PublicFeedQuery;
import pt.ua.hipereats.application.port.in.PublicStation;
import pt.ua.hipereats.application.port.out.PublicFeedRepository;
import pt.ua.hipereats.application.port.out.PublicFeedRepository.LocatedStore;
import pt.ua.hipereats.application.port.out.PublicFeedRepository.ScooterCount;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * The stations of the public GBFS feed (HE-873): the stores that have a position, with their scooters. The feed
 * needs no token, so it reads every station in one query.
 */
@Service
public class PublicFeedService implements PublicFeedQuery {

    private final PublicFeedRepository feed;

    public PublicFeedService(PublicFeedRepository feed) {
        this.feed = feed;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PublicStation> stations() {
        return feed.locatedStoresWithTheirScooters().stream()
                .map(PublicFeedService::stationOf)
                .toList();
    }

    /** Only an available scooter can be reserved; one in maintenance or not yet activated is disabled. */
    private static PublicStation stationOf(LocatedStore located) {
        Map<ScooterType, Integer> available = new EnumMap<>(ScooterType.class);
        for (ScooterType type : ScooterType.values()) {
            available.put(type, 0);
        }
        int disabled = 0;
        for (ScooterCount count : located.scooters()) {
            if (count.state() == ScooterState.AVAILABLE) {
                available.merge(count.type(), count.count(), Integer::sum);
            } else if (count.state() == ScooterState.MAINTENANCE || count.state() == ScooterState.INACTIVE) {
                disabled += count.count();
            }
        }
        RegisteredStore store = located.store();
        return new PublicStation(
                store.id(), store.name(), store.position(), store.fleetCapacity(), available, disabled);
    }
}
