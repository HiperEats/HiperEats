package pt.ua.hipereats.domain.charge;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
}
