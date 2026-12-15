package pt.ua.hipereats.application;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.PublicFeedQuery;
import pt.ua.hipereats.application.port.in.PublicStation;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.StoreRegistry;
import pt.ua.hipereats.application.port.out.StoreRepository;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.fleet.StoreSummary;

/** The stations of the public GBFS feed (HE-873): the stores that have a position, with their scooters. */
@Service
public class PublicFeedService implements PublicFeedQuery {

    private final StoreRepository stores;
    private final StoreRegistry registry;
    private final ScooterRepository scooters;

    public PublicFeedService(StoreRepository stores, StoreRegistry registry, ScooterRepository scooters) {
        this.stores = stores;
        this.registry = registry;
        this.scooters = scooters;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PublicStation> stations() {
        return stores.listAll().stream()
                .map(this::stationOf)
                .flatMap(java.util.Optional::stream)
                .toList();
    }

    private java.util.Optional<PublicStation> stationOf(StoreSummary summary) {
        return registry.find(summary.id())
                .filter(store -> store.position() != null)
                .map(store -> stationOf(store, scooters.findByStore(store.id())));
    }

    private static PublicStation stationOf(RegisteredStore store, List<Scooter> fleet) {
        Map<ScooterType, Integer> available = new EnumMap<>(ScooterType.class);
        for (ScooterType type : ScooterType.values()) {
            available.put(type, 0);
        }
        int disabled = 0;
        for (Scooter scooter : fleet) {
            if (scooter.state() == ScooterState.AVAILABLE) {
                available.merge(scooter.type(), 1, Integer::sum);
            } else if (scooter.state() == ScooterState.MAINTENANCE || scooter.state() == ScooterState.INACTIVE) {
                disabled++;
            }
        }
        return new PublicStation(
                store.id(), store.name(), store.position(), store.fleetCapacity(), available, disabled);
    }
}
