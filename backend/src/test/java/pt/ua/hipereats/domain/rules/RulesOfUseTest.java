package pt.ua.hipereats.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The two rules of use the chain manager changes: the reservation validity (BR5) and the low-battery alert
 * level (BR8). The limits are an assumption of HE-483, not in the specification: 1 to 60 minutes and 1 to 99 %.
 */
class RulesOfUseTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 10, 60})
    @Requirement("HE-483")
    @DisplayName("BR5: a validity from 1 to 60 minutes is accepted")
    void whenValidityIsFrom1To60Minutes_thenItIsAccepted(int minutes) {
        assertThat(new RulesOfUse(minutes, 15).reservationValidityMinutes()).isEqualTo(minutes);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 61, -1})
    @Requirement("HE-483")
    @DisplayName("BR5: a validity of 0 or less, or above 60 minutes, is refused")
    void whenValidityIsOutOfRange_thenItIsRefused(int minutes) {
        assertThatThrownBy(() -> new RulesOfUse(minutes, 15))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("validity");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 20, 99})
    @Requirement("HE-483")
    @DisplayName("BR8: an alert level from 1 to 99 % is accepted")
    void whenAlertLevelIsFrom1To99Percent_thenItIsAccepted(int percent) {
        assertThat(new RulesOfUse(15, percent).lowBatteryAlertLevelPercent()).isEqualTo(percent);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 100, -1})
    @Requirement("HE-483")
    @DisplayName("BR8: an alert level of 0 or less, or of 100 % or more, is refused")
    void whenAlertLevelIsOutOfRange_thenItIsRefused(int percent) {
        assertThatThrownBy(() -> new RulesOfUse(15, percent))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("alert level");
    }
}
