package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.FleetScooter;
import pt.ua.hipereats.application.port.in.StoreFleetState;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.StoreRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.fleet.Store;
import pt.ua.hipereats.domain.fleet.StoreSummary;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * The fleet state per store of the operator dashboard (HE-61). Decisions (André, 2026-12-03):
 * retired scooters are not counted; every scooter except the retired ones can be on the low-battery
 * list; a scooter that has not reported telemetry yet is not on it.
 */
class FleetStateServiceTest {

    private static final long AVEIRO = 1L;
    private static final long ILHAVO = 2L;

    /** The stores, by name; the order of the list is the repository's (by name). */
    private static final class InMemoryStores implements StoreRepository {
        private final List<StoreSummary> stores = new ArrayList<>();

        @Override
        public Optional<Store> findAndLock(long storeId) {
            throw new UnsupportedOperationException("the fleet state does not lock stores");
        }

        @Override
        public boolean exists(long storeId) {
            return stores.stream().anyMatch(s -> s.id() == storeId);
        }

        @Override
        public List<StoreSummary> listAll() {
            return List.copyOf(stores);
        }
    }

    /** Scooters kept in memory; the query on PostgreSQL is covered by PersistenceIT and HE-61's scenarios. */
    private static final class InMemoryScooters implements ScooterRepository {
        private final List<Scooter> scooters = new ArrayList<>();

        @Override
        public void add(Scooter scooter) {
            scooters.add(scooter);
        }

        @Override
        public Optional<Scooter> findByCode(String code) {
            return scooters.stream().filter(s -> s.code().equals(code)).findFirst();
        }

        @Override
        public List<Scooter> findByStore(long storeId) {
            return scooters.stream().filter(s -> s.storeId() == storeId).toList();
        }

        @Override
        public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
            return findByStore(storeId).stream().filter(s -> s.state() == state).toList();
        }

        @Override
        public Optional<Scooter> findAndLock(String code) {
            throw new UnsupportedOperationException("the fleet state does not lock scooters");
        }

        @Override
        public void update(Scooter scooter, ScooterState from) {
            throw new UnsupportedOperationException("the fleet state does not change scooters");
        }
    }

    private static final class InMemoryTelemetry implements TelemetryRepository {
        private final Map<String, TelemetryReading> latest = new HashMap<>();

        @Override
        public Optional<TelemetryReading> findLatest(String scooterCode) {
            return Optional.ofNullable(latest.get(scooterCode));
        }

        @Override
        public void saveLatest(TelemetryReading reading) {
            latest.put(reading.scooterCode(), reading);
        }
    }

    private final InMemoryStores stores = new InMemoryStores();
    private final InMemoryScooters scooters = new InMemoryScooters();
    private final InMemoryTelemetry telemetry = new InMemoryTelemetry();
    private final FleetStateService service =
            new FleetStateService(stores, scooters, telemetry, new LowBatteryRule(15));

    private void store(long id, String name) {
        stores.stores.add(new StoreSummary(id, name));
    }

    private void scooter(long store, String code, ScooterState state) {
        scooters.add(new Scooter(code, ScooterType.STANDARD, state, store));
    }

    private void scooter(long store, String code, ScooterState state, int battery) {
        scooter(store, code, state);
        telemetry.saveLatest(new TelemetryReading(
                code, OffsetDateTime.parse("2026-12-03T10:00:00Z"), battery, 40.6405, -8.6538, true, null));
    }

    private StoreFleetState stateOf(long storeId) {
        return service.fleetState().stream()
                .filter(s -> s.storeId() == storeId)
                .findFirst()
                .orElseThrow();
    }

    private static List<String> codes(List<FleetScooter> list) {
        return list.stream().map(FleetScooter::code).toList();
    }

    @Test
    @Requirement("HE-61")
    void whenTheFleetStateIsAsked_thenEveryStoreIsListedInTheOrderOfTheRepository() {
        store(AVEIRO, "Aveiro");
        store(ILHAVO, "Ílhavo");

        assertThat(service.fleetState())
                .extracting(StoreFleetState::storeId, StoreFleetState::storeName)
                .containsExactly(tuple(AVEIRO, "Aveiro"), tuple(ILHAVO, "Ílhavo"));
    }

    @Test
    @Requirement("HE-61")
    void whenAStoreHasScooters_thenEachStateExceptRetiredIsCounted() {
        store(AVEIRO, "Aveiro");
        scooter(AVEIRO, "AV-01", ScooterState.AVAILABLE);
        scooter(AVEIRO, "AV-02", ScooterState.AVAILABLE);
        scooter(AVEIRO, "AV-03", ScooterState.IN_USE);
        scooter(AVEIRO, "AV-04", ScooterState.MAINTENANCE);
        scooter(AVEIRO, "AV-05", ScooterState.RETIRED);

        assertThat(stateOf(AVEIRO).scootersByState())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        ScooterState.INACTIVE, 0,
                        ScooterState.AVAILABLE, 2,
                        ScooterState.RESERVED, 0,
                        ScooterState.IN_USE, 1,
                        ScooterState.MAINTENANCE, 1));
    }

    @Test
    @Requirement("HE-61")
    void whenAStoreHasNoScooters_thenEveryStateCountsZero() {
        store(AVEIRO, "Aveiro");

        StoreFleetState aveiro = stateOf(AVEIRO);

        assertThat(aveiro.scootersByState())
                .hasSize(5)
                .allSatisfy((state, count) -> assertThat(count).isZero());
        assertThat(aveiro.inMaintenance()).isEmpty();
        assertThat(aveiro.lowBattery()).isEmpty();
    }

    @Test
    @Requirement("HE-61")
    void whenScootersOfAnotherStoreExist_thenTheyAreNotCountedInThisOne() {
        store(AVEIRO, "Aveiro");
        store(ILHAVO, "Ílhavo");
        scooter(ILHAVO, "IL-01", ScooterState.AVAILABLE);

        assertThat(stateOf(AVEIRO).scootersByState()).containsEntry(ScooterState.AVAILABLE, 0);
        assertThat(stateOf(ILHAVO).scootersByState()).containsEntry(ScooterState.AVAILABLE, 1);
    }

    @Test
    @Requirement("HE-61")
    void whenScootersAreInMaintenance_thenTheyAreListedByCodeWithTheirBattery() {
        store(AVEIRO, "Aveiro");
        scooter(AVEIRO, "AV-09", ScooterState.MAINTENANCE, 40);
        scooter(AVEIRO, "AV-02", ScooterState.MAINTENANCE);
        scooter(AVEIRO, "AV-05", ScooterState.AVAILABLE, 80);

        assertThat(stateOf(AVEIRO).inMaintenance())
                .containsExactly(
                        new FleetScooter("AV-02", ScooterType.STANDARD, ScooterState.MAINTENANCE, null),
                        new FleetScooter("AV-09", ScooterType.STANDARD, ScooterState.MAINTENANCE, 40));
    }

    @Test
    @Requirement("HE-61")
    @DisplayName("BR8: a scooter at the alert level (15 %) is on the low-battery list")
    void whenBatteryAt15Percent_thenTheScooterIsOnTheLowBatteryList() {
        store(AVEIRO, "Aveiro");
        scooter(AVEIRO, "AV-01", ScooterState.AVAILABLE, 15);

        assertThat(stateOf(AVEIRO).lowBattery())
                .containsExactly(new FleetScooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, 15));
    }

    @Test
    @Requirement("HE-61")
    @DisplayName("BR8: a scooter at 16 % is not on the low-battery list")
    void whenBatteryAt16Percent_thenTheScooterIsNotOnTheLowBatteryList() {
        store(AVEIRO, "Aveiro");
        scooter(AVEIRO, "AV-01", ScooterState.AVAILABLE, 16);

        assertThat(stateOf(AVEIRO).lowBattery()).isEmpty();
    }

    @Test
    @Requirement("HE-61")
    @DisplayName("BR8: every scooter except the retired ones can be on the low-battery list")
    void whenScootersInEveryStateHaveLowBattery_thenAllButTheRetiredOneAreListed() {
        store(AVEIRO, "Aveiro");
        scooter(AVEIRO, "AV-01", ScooterState.INACTIVE, 10);
        scooter(AVEIRO, "AV-02", ScooterState.AVAILABLE, 10);
        scooter(AVEIRO, "AV-03", ScooterState.RESERVED, 10);
        scooter(AVEIRO, "AV-04", ScooterState.IN_USE, 10);
        scooter(AVEIRO, "AV-05", ScooterState.MAINTENANCE, 10);
        scooter(AVEIRO, "AV-06", ScooterState.RETIRED, 10);

        assertThat(codes(stateOf(AVEIRO).lowBattery()))
                .containsExactlyInAnyOrder("AV-01", "AV-02", "AV-03", "AV-04", "AV-05");
    }

    @Test
    @Requirement("HE-61")
    void whenAScooterHasNotReportedTelemetry_thenItIsNotOnTheLowBatteryList() {
        store(AVEIRO, "Aveiro");
        scooter(AVEIRO, "AV-01", ScooterState.AVAILABLE);

        assertThat(stateOf(AVEIRO).lowBattery()).isEmpty();
    }

    @Test
    @Requirement("HE-61")
    void whenSeveralScootersHaveLowBattery_thenTheEmptiestComesFirstAndTiesGoByCode() {
        store(AVEIRO, "Aveiro");
        scooter(AVEIRO, "AV-03", ScooterState.AVAILABLE, 12);
        scooter(AVEIRO, "AV-02", ScooterState.AVAILABLE, 5);
        scooter(AVEIRO, "AV-01", ScooterState.AVAILABLE, 12);

        assertThat(codes(stateOf(AVEIRO).lowBattery())).containsExactly("AV-02", "AV-01", "AV-03");
    }
}
