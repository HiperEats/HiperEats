package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;

/** An operator sends a scooter to maintenance (HE-200; Product Specification, 3.3). */
class ScooterSendToMaintenanceTest {

    private static Scooter scooterIn(ScooterState state) {
        return new Scooter("AV-01", ScooterType.STANDARD, state, 7L);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR8: an available scooter sent to maintenance keeps its code, type and store")
    void whenAvailableScooterIsSentToMaintenance_thenItIsInMaintenanceAndKeepsItsCodeTypeAndStore() {
        Scooter sent = scooterIn(ScooterState.AVAILABLE).sendToMaintenance();

        assertThat(sent).isEqualTo(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.MAINTENANCE, 7L));
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @DisplayName("BR8: a scooter that is not available cannot be sent to maintenance")
    @EnumSource(value = ScooterState.class, mode = Mode.EXCLUDE, names = "AVAILABLE")
    void whenScooterIsNotAvailable_thenItCannotBeSentToMaintenance(ScooterState state) {
        Scooter scooter = scooterIn(state);

        assertThatThrownBy(scooter::sendToMaintenance)
                .isInstanceOf(ScooterStateChangeRefusedException.class)
                .hasMessage("Scooter AV-01 cannot go from " + state + " to MAINTENANCE");
    }
}
