package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Map;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.PublicStation;
import pt.ua.hipereats.application.port.out.PublicFeedRepository;
import pt.ua.hipereats.application.port.out.PublicFeedRepository.LocatedStore;
import pt.ua.hipereats.application.port.out.PublicFeedRepository.ScooterCount;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** The stations of the public GBFS feed (HE-873); the feed itself against the official schemas is in GbfsFeedContractIT. */
class PublicFeedServiceTest {

    private static final RegisteredStore AVEIRO =
            new RegisteredStore(1, "Aveiro", "Rua Direita 10, Aveiro", new GeoPosition(40.6405, -8.6538), 10);
    private static final RegisteredStore ILHAVO =
            new RegisteredStore(2, "Ílhavo", "Avenida Central 1, Ílhavo", new GeoPosition(40.6000, -8.6667), 6);

    private static PublicFeedService serviceWith(LocatedStore... stores) {
        PublicFeedRepository feed = () -> List.of(stores);
        return new PublicFeedService(feed);
    }

    @Test
    @Requirement("HE-873")
    void whenAStoreHasScootersInEveryState_thenOnlyTheAvailableOnesCountByTypeAndMaintenanceAndInactiveAreDisabled() {
        PublicFeedService service = serviceWith(new LocatedStore(
                AVEIRO,
                List.of(
                        new ScooterCount(ScooterType.STANDARD, ScooterState.AVAILABLE, 3),
                        new ScooterCount(ScooterType.LONG_RANGE, ScooterState.AVAILABLE, 1),
                        new ScooterCount(ScooterType.STANDARD, ScooterState.MAINTENANCE, 2),
                        new ScooterCount(ScooterType.LONG_RANGE, ScooterState.INACTIVE, 1),
                        new ScooterCount(ScooterType.STANDARD, ScooterState.RESERVED, 1),
                        new ScooterCount(ScooterType.STANDARD, ScooterState.IN_USE, 1),
                        new ScooterCount(ScooterType.LONG_RANGE, ScooterState.RETIRED, 1))));

        PublicStation station = service.stations().getFirst();

        assertThat(station.available())
                .containsExactlyInAnyOrderEntriesOf(Map.of(ScooterType.STANDARD, 3, ScooterType.LONG_RANGE, 1));
        assertThat(station.availableTotal()).isEqualTo(4);
        assertThat(station.disabled()).isEqualTo(3);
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
