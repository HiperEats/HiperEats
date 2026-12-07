package pt.ua.hipereats.application;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.FleetScooter;
import pt.ua.hipereats.application.port.in.FleetStateQuery;
import pt.ua.hipereats.application.port.in.StoreFleetState;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.StoreRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.StoreSummary;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * The fleet state per store of the operator dashboard (HE-61). Retired scooters are left out: they are
 * no longer part of the fleet.
 */
@Service
public class FleetStateService implements FleetStateQuery {

    /** The lowest battery first; scooters with the same battery by code. */
    private static final Comparator<FleetScooter> EMPTIEST_FIRST =
            Comparator.comparing(FleetScooter::batteryPercent).thenComparing(FleetScooter::code);

    private final StoreRepository stores;
    private final ScooterRepository scooters;
    private final TelemetryRepository telemetry;
    private final LowBatteryRule lowBatteryRule;

    public FleetStateService(
            StoreRepository stores,
            ScooterRepository scooters,
            TelemetryRepository telemetry,
            LowBatteryRule lowBatteryRule) {
        this.stores = stores;
        this.scooters = scooters;
        this.telemetry = telemetry;
        this.lowBatteryRule = lowBatteryRule;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StoreFleetState> fleetState() {
        return stores.listAll().stream().map(this::stateOf).toList();
    }

    private StoreFleetState stateOf(StoreSummary store) {
        List<FleetScooter> fleet = scooters.findByStore(store.id()).stream()
                .filter(scooter -> scooter.state() != ScooterState.RETIRED)
                .map(this::withBattery)
                .toList();
        return new StoreFleetState(
                store.id(),
                store.name(),
                countByState(fleet),
                fleet.stream()
                        .filter(scooter -> scooter.state() == ScooterState.MAINTENANCE)
                        .sorted(Comparator.comparing(FleetScooter::code))
                        .toList(),
                fleet.stream()
                        .filter(scooter ->
                                scooter.batteryPercent() != null && lowBatteryRule.isLow(scooter.batteryPercent()))
                        .sorted(EMPTIEST_FIRST)
                        .toList());
    }

    private static Map<ScooterState, Integer> countByState(List<FleetScooter> fleet) {
        Map<ScooterState, Integer> counts = new EnumMap<>(ScooterState.class);
        for (ScooterState state : ScooterState.values()) {
            if (state != ScooterState.RETIRED) {
                counts.put(state, 0);
            }
        }
        fleet.forEach(scooter -> counts.merge(scooter.state(), 1, Integer::sum));
        return counts;
    }

    private FleetScooter withBattery(Scooter scooter) {
        Integer battery = telemetry
                .findLatest(scooter.code())
                .map(TelemetryReading::batteryPercent)
                .orElse(null);
        return new FleetScooter(scooter.code(), scooter.type(), scooter.state(), battery);
    }
}
