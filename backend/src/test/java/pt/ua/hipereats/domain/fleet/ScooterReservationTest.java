package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;

/** A courier reserves a scooter for a delivery (HE-33; Product Specification, 3.3). */
class ScooterReservationTest {

    private static Scooter scooterIn(ScooterState state) {
        return new Scooter("AV-01", ScooterType.STANDARD, state, 7L);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("A reservation takes an available scooter: it becomes RESERVED and keeps its code, type and store")
    void whenAvailableScooterIsReserved_thenItIsReservedAndKeepsItsCodeTypeAndStore() {
        Scooter reserved = scooterIn(ScooterState.AVAILABLE).reserve();

        assertThat(reserved).isEqualTo(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.RESERVED, 7L));
    }

    @Requirement("HE-33")
    @ParameterizedTest
    @EnumSource(value = ScooterState.class, mode = Mode.EXCLUDE, names = "AVAILABLE")
    void whenScooterIsNotAvailable_thenItCannotBeReserved(ScooterState state) {
        Scooter scooter = scooterIn(state);

        assertThatThrownBy(scooter::reserve)
                .isInstanceOf(ScooterStateChangeRefusedException.class)
                .hasMessage("Scooter AV-01 cannot go from " + state + " to RESERVED");
    }
}
