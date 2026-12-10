package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ParkingAreaRuleTest {

    private static final GeoPosition STORE = new GeoPosition(40.6405, -8.6538);
    private final ParkingAreaRule rule = new ParkingAreaRule(50);

    @ParameterizedTest(name = "{0} m from the store: inside = {1}")
    @Requirement("HE-34")
    @CsvSource({"0, true", "10, true", "49.99, true", "50, true", "50.01, false", "51, false", "4583, false"})
    @DisplayName("BR12: the parking area of a store has a radius of 50 m")
    void whenTheScooterIsAtThisDistanceFromItsStore_thenItIsInsideTheParkingAreaOnlyUpTo50Metres(
            double metres, boolean inside) {
        assertThat(rule.contains(STORE, Positions.north(STORE, metres))).isEqualTo(inside);
    }

    @ParameterizedTest(name = "{0} m from the store is told as {1} m")
    @Requirement("HE-34")
    @CsvSource({"50, 50", "50.3, 51", "51, 51", "10.01, 11"})
    @DisplayName("BR12: the distance told to the courier is rounded up, so it never looks inside the area")
    void whenTheScooterIsOutsideTheArea_thenTheDistanceToldIsRoundedUpToTheMetre(double metres, long told) {
        assertThat(rule.metresBetween(STORE, Positions.north(STORE, metres))).isEqualTo(told);
    }
}
