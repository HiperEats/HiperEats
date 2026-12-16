package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.PublicStation;
import pt.ua.hipereats.application.port.out.PublicFeedRepository;
import pt.ua.hipereats.application.port.out.PublicFeedRepository.LocatedStore;
import pt.ua.hipereats.application.port.out.PublicFeedRepository.ScooterCount;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/** The stations of the public GBFS feed (HE-873); the feed itself against the official schemas is in GbfsFeedContractIT. */
class PublicFeedServiceTest {

    private static final RegisteredStore AVEIRO =
            new RegisteredStore(1, "Aveiro", "Rua Direita 10, Aveiro", new GeoPosition(40.6405, -8.6538), 10);
    private static final RegisteredStore ILHAVO =
            new RegisteredStore(2, "Ílhavo", "Avenida Central 1, Ílhavo", new GeoPosition(40.6000, -8.6667), 6);

    private final Map<String, TelemetryReading> readings = new HashMap<>();

    private final TelemetryRepository telemetry = new TelemetryRepository() {
        @Override
        public Optional<TelemetryReading> findLatest(String scooterCode) {
            return Optional.ofNullable(readings.get(scooterCode));
        }

        @Override
        public void saveLatest(TelemetryReading reading) {
            readings.put(reading.scooterCode(), reading);
        }
    };

    private PublicFeedService serviceWith(LocatedStore... stores) {
        PublicFeedRepository feed = () -> List.of(stores);
        return new PublicFeedService(feed, telemetry);
    }

    /** The scooters of these codes have reported this battery level, at this moment. */
    private void report(String code, int battery, String at) {
        readings.put(
                code,
                new TelemetryReading(
                        code,
                        OffsetDateTime.ofInstant(Instant.parse(at), ZoneOffset.UTC),
                        battery,
                        40.64,
                        -8.65,
                        true,
                        null));
    }

    private static ScooterCount group(ScooterType type, ScooterState state, String... codes) {
        return new ScooterCount(type, state, List.of(codes));
    }

    @Test
    @Requirement("HE-873")
    void whenAStoreHasScootersInEveryState_thenOnlyTheAvailableOnesCountByTypeAndMaintenanceAndInactiveAreDisabled() {
        for (String code : List.of("S1", "S2", "S3", "L1")) {
            report(code, 80, "2026-12-01T10:00:00Z");
        }
        PublicFeedService service = serviceWith(new LocatedStore(
                AVEIRO,
                List.of(
                        group(ScooterType.STANDARD, ScooterState.AVAILABLE, "S1", "S2", "S3"),
                        group(ScooterType.LONG_RANGE, ScooterState.AVAILABLE, "L1"),
                        group(ScooterType.STANDARD, ScooterState.MAINTENANCE, "M1", "M2"),
                        group(ScooterType.LONG_RANGE, ScooterState.INACTIVE, "I1"),
                        group(ScooterType.STANDARD, ScooterState.RESERVED, "R1"),
                        group(ScooterType.STANDARD, ScooterState.IN_USE, "U1"),
                        group(ScooterType.LONG_RANGE, ScooterState.RETIRED, "X1"))));

        PublicStation station = service.stations().getFirst();

        assertThat(station.available())
                .containsExactlyInAnyOrderEntriesOf(Map.of(ScooterType.STANDARD, 3, ScooterType.LONG_RANGE, 1));
        assertThat(station.availableTotal()).isEqualTo(4);
        assertThat(station.disabled()).isEqualTo(3);
    }

    @Test
    @Requirement("HE-873")
    void whenAnAvailableScooterHasNoReadingOrZeroBattery_thenItIsNotCountedBecauseBR1RefusesItForEveryDelivery() {
        report("S-usable", 1, "2026-12-01T10:00:00Z");
        report("S-empty", 0, "2026-12-01T10:00:00Z");
        report("L-usable", 60, "2026-12-01T10:00:00Z");
        report("L-empty", 0, "2026-12-01T10:00:00Z");
        // "S-silent" and "L-silent" have never reported.
        PublicFeedService service = serviceWith(new LocatedStore(
                AVEIRO,
                List.of(
                        group(ScooterType.STANDARD, ScooterState.AVAILABLE, "S-empty", "S-silent", "S-usable"),
                        group(ScooterType.LONG_RANGE, ScooterState.AVAILABLE, "L-empty", "L-silent", "L-usable"))));

        PublicStation station = service.stations().getFirst();

        assertThat(station.available())
                .containsExactlyInAnyOrderEntriesOf(Map.of(ScooterType.STANDARD, 1, ScooterType.LONG_RANGE, 1));
        assertThat(station.availableTotal()).isEqualTo(2);
    }

    @Test
    @Requirement("HE-873")
    void whenScootersHaveReportedAtDifferentTimes_thenTheStationWasLastReportedWhenTheLatestOneDid() {
        report("S1", 80, "2026-12-01T10:00:00Z");
        report("S2", 0, "2026-12-01T10:30:00Z");
        report("M1", 50, "2026-12-01T09:00:00Z");
        PublicFeedService service = serviceWith(new LocatedStore(
                AVEIRO,
                List.of(
                        group(ScooterType.STANDARD, ScooterState.AVAILABLE, "S1", "S2"),
                        group(ScooterType.STANDARD, ScooterState.MAINTENANCE, "M1"))));

        PublicStation station = service.stations().getFirst();

        assertThat(station.lastReported()).isEqualTo(Instant.parse("2026-12-01T10:30:00Z"));
    }

    @Test
    @Requirement("HE-873")
    void whenNoScooterOfAStoreHasReported_thenTheStationHasNoLastReport() {
        PublicFeedService service = serviceWith(
                new LocatedStore(AVEIRO, List.of(group(ScooterType.STANDARD, ScooterState.AVAILABLE, "S-silent"))));

        assertThat(service.stations().getFirst().lastReported()).isNull();
    }

    @Test
    @Requirement("HE-873")
    void whenAStoreHasNoScooters_thenEveryTypeIsListedWithZeroAndNothingIsDisabled() {
        PublicFeedService service = serviceWith(new LocatedStore(ILHAVO, List.of()));

        PublicStation station = service.stations().getFirst();

        assertThat(station.available())
                .containsExactlyInAnyOrderEntriesOf(Map.of(ScooterType.STANDARD, 0, ScooterType.LONG_RANGE, 0));
        assertThat(station.disabled()).isZero();
    }

    @Test
    @Requirement("HE-873")
    void whenSeveralStoresHaveAPosition_thenEachIsAStationWithItsNamePositionAndCapacityInTheOrderGiven() {
        PublicFeedService service =
                serviceWith(new LocatedStore(AVEIRO, List.of()), new LocatedStore(ILHAVO, List.of()));

        List<PublicStation> stations = service.stations();

        assertThat(stations)
                .extracting(
                        PublicStation::storeId, PublicStation::name, PublicStation::position, PublicStation::capacity)
                .containsExactly(
                        Tuple.tuple(1L, "Aveiro", AVEIRO.position(), 10),
                        Tuple.tuple(2L, "Ílhavo", ILHAVO.position(), 6));
    }
}
