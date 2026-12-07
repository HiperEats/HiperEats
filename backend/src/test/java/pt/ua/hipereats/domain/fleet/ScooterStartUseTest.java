package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;

/** A courier starts a use of a scooter (HE-32; Product Specification, 3.3). */
@Requirement("HE-32")
class ScooterStartUseTest {

    private static Scooter scooterIn(ScooterState state) {
        return new Scooter("AV-01", ScooterType.STANDARD, state, 7L);
    }

    @Test
    void whenAvailableScooterStartsAUse_thenItIsInUseAndKeepsItsCodeTypeAndStore() {
        Scooter inUse = scooterIn(ScooterState.AVAILABLE).startUse();

        assertThat(inUse).isEqualTo(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.IN_USE, 7L));
    }

    @ParameterizedTest
    @EnumSource(value = ScooterState.class, mode = Mode.EXCLUDE, names = "AVAILABLE")
    void whenScooterIsNotAvailable_thenAUseCannotStartRightAway(ScooterState state) {
        Scooter scooter = scooterIn(state);

        assertThatThrownBy(scooter::startUse)
                .isInstanceOf(ScooterStateChangeRefusedException.class)
                .hasMessage("Scooter AV-01 cannot go from " + state + " to IN_USE");
    }

    @Test
    @DisplayName("BR5: the reserved scooter goes from RESERVED to IN_USE")
    void whenReservedScooterStartsItsUse_thenItIsInUse() {
        Scooter inUse = scooterIn(ScooterState.RESERVED).startReservedUse();

        assertThat(inUse.state()).isEqualTo(ScooterState.IN_USE);
    }

    @ParameterizedTest
    @EnumSource(value = ScooterState.class, mode = Mode.EXCLUDE, names = "RESERVED")
    void whenScooterIsNotReserved_thenAReservedUseCannotStart(ScooterState state) {
        Scooter scooter = scooterIn(state);

        assertThatThrownBy(scooter::startReservedUse)
                .isInstanceOf(ScooterStateChangeRefusedException.class);
    }
}
