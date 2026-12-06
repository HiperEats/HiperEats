package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** BR8 with the default value of the Product Specification (3.2): the alert level is 15 %. */
class LowBatteryRuleTest {

    private final LowBatteryRule rule = new LowBatteryRule(15);

    @Test
    @Requirement("HE-61")
    @DisplayName("BR8: a battery at 15 % is at the alert level")
    void whenBatteryAt15Percent_thenItIsLow() {
        assertThat(rule.isLow(15)).isTrue();
    }

    @Test
    @Requirement("HE-61")
    @DisplayName("BR8: a battery at 16 % is above the alert level")
    void whenBatteryAt16Percent_thenItIsNotLow() {
        assertThat(rule.isLow(16)).isFalse();
    }

    @Test
    @Requirement("HE-61")
    @DisplayName("BR8: an empty battery is below the alert level")
    void whenBatteryAt0Percent_thenItIsLow() {
        assertThat(rule.isLow(0)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 101})
    @Requirement("HE-61")
    void whenAlertLevelIsNotAPercentage_thenTheRuleIsRefused(int level) {
        assertThatThrownBy(() -> new LowBatteryRule(level))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("alert level");
    }
}
