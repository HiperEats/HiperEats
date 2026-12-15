package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GeoPositionTest {

    private static final GeoPosition AVEIRO = new GeoPosition(40.6405, -8.6538);
    private static final GeoPosition ILHAVO = new GeoPosition(40.6005, -8.6669);

    @Test
    @Requirement("HE-34")
    void whenBothPositionsAreTheSame_thenTheDistanceIsZero() {
        assertThat(AVEIRO.distanceMetersTo(AVEIRO)).isZero();
    }

    @Test
    @Requirement("HE-34")
    void whenTheStoresOfAveiroAndIlhavo_thenTheyAreAbout4583MetresApart() {
        assertThat(AVEIRO.distanceMetersTo(ILHAVO)).isCloseTo(4583.16, within(0.1));
        assertThat(ILHAVO.distanceMetersTo(AVEIRO)).isCloseTo(4583.16, within(0.1));
    }

    @Test
    @Requirement("HE-34")
    void whenAPositionIsMovedNorth_thenItIsThatManyMetresAway() {
        assertThat(AVEIRO.distanceMetersTo(Positions.north(AVEIRO, 50))).isCloseTo(50, within(0.001));
    }

    @ParameterizedTest
    @Requirement("HE-34")
    @CsvSource({"90.1, 0", "-90.1, 0", "0, 180.1", "0, -180.1"})
    void whenTheCoordinatesAreOutOfRange_thenThePositionIsRefused(double latitude, double longitude) {
        assertThatThrownBy(() -> new GeoPosition(latitude, longitude)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @CsvSource({"NaN, 0", "0, NaN", "Infinity, 0", "0, -Infinity"})
    void whenACoordinateIsNotANumber_thenThePositionIsRefused(double latitude, double longitude) {
        // NaN is neither below nor above a limit, so a check made only with < and > would let it through.
        assertThatThrownBy(() -> new GeoPosition(latitude, longitude)).isInstanceOf(IllegalArgumentException.class);
    }
}
