package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Requirement("HE-34")
class ParkingAreaRuleTest {

    private static final GeoPosition STORE = new GeoPosition(40.6405, -8.6538);
    private final ParkingAreaRule rule = new ParkingAreaRule(50);

    @ParameterizedTest(name = "{0} m from the store: inside = {1}")
    @CsvSource({"0, true", "10, true", "49.99, true", "50, true", "50.01, false", "51, false", "4583, false"})
    @DisplayName("BR12: the parking area of a store has a radius of 50 m")
    void whenTheScooterIsAtThisDistanceFromItsStore_thenItIsInsideTheParkingAreaOnlyUpTo50Metres(
            double metres, boolean inside) {
        assertThat(rule.contains(STORE, Positions.north(STORE, metres))).isEqualTo(inside);
    }
}
