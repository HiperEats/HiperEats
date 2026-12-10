package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;

class ScooterEndUseTest {

    private static Scooter in(ScooterState state) {
        return new Scooter("AV-01", ScooterType.STANDARD, state, 10L);
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a scooter locked at its store goes from IN_USE to AVAILABLE")
    void whenTheUseEnds_thenTheScooterIsAvailableAndKeepsItsCodeTypeAndStore() {
        assertThat(in(ScooterState.IN_USE).endUse())
                .isEqualTo(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, 10L));
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR8: a use ended with low battery or a fault goes from IN_USE to MAINTENANCE")
    void whenTheUseEndsInMaintenance_thenTheScooterIsInMaintenance() {
        assertThat(in(ScooterState.IN_USE).endUseInMaintenance().state()).isEqualTo(ScooterState.MAINTENANCE);
    }

    @ParameterizedTest
    @Requirement("HE-34")
    @EnumSource(value = ScooterState.class, mode = Mode.EXCLUDE, names = "IN_USE")
    void whenTheScooterIsNotInUse_thenItsUseCannotEnd(ScooterState state) {
        Scooter scooter = in(state);

        assertThatThrownBy(scooter::endUse).isInstanceOf(ScooterStateChangeRefusedException.class);
        assertThatThrownBy(scooter::endUseInMaintenance).isInstanceOf(ScooterStateChangeRefusedException.class);
    }
}
