package pt.ua.hipereats.domain.charge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** The contract value of a damaged or missing scooter, charged to the chain (HE-205, BR11). */
class DamageRuleTest {

    private final DamageRule rule = new DamageRule(new BigDecimal("600.00"), new BigDecimal("900.00"));

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a damaged or missing standard scooter is charged at € 600")
    void whenTheScooterIsStandard_thenTheChargeIsItsContractValue() {
        assertThat(rule.chargeFor(ScooterType.STANDARD)).isEqualByComparingTo("600.00");
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a damaged or missing long-range scooter is charged at € 900")
    void whenTheScooterIsLongRange_thenTheChargeIsItsContractValue() {
        assertThat(rule.chargeFor(ScooterType.LONG_RANGE)).isEqualByComparingTo("900.00");
    }

    @ParameterizedTest(name = "standard {0}, long range {1}")
    @CsvSource({"0, 900.00", "600.00, 0", "-1, 900.00", "600.00, -0.01"})
    @Requirement("HE-205")
    @DisplayName("BR11: a contract value that is not positive is refused, so a bad configuration stops the start-up")
    void whenAContractValueIsNotPositive_thenTheRuleIsRefused(BigDecimal standard, BigDecimal longRange) {
        assertThatThrownBy(() -> new DamageRule(standard, longRange)).isInstanceOf(IllegalArgumentException.class);
    }
}
