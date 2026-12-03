package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** BR14 with the value of the Product Specification (3.2): a standard scooter serves up to 2 km. */
class ScooterTypeRuleTest {

    private final ScooterTypeRule rule = new ScooterTypeRule(new BigDecimal("2"));

    private static BigDecimal km(String value) {
        return new BigDecimal(value);
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: a standard scooter serves a delivery at 2.00 km")
    void whenStandardScooterAndDeliveryAt2Km_thenServed() {
        assertThat(rule.serves(ScooterType.STANDARD, km("2.00"))).isTrue();
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: a standard scooter does not serve a delivery at 2.01 km")
    void whenStandardScooterAndDeliveryAt2Point01Km_thenNotServed() {
        assertThat(rule.serves(ScooterType.STANDARD, km("2.01"))).isFalse();
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: a long-range scooter serves a delivery at 2.01 km")
    void whenLongRangeScooterAndDeliveryAt2Point01Km_thenServed() {
        assertThat(rule.serves(ScooterType.LONG_RANGE, km("2.01"))).isTrue();
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: a long-range scooter serves a delivery at 2.00 km too")
    void whenLongRangeScooterAndDeliveryAt2Km_thenServed() {
        assertThat(rule.serves(ScooterType.LONG_RANGE, km("2.00"))).isTrue();
    }

    /** The limit is configuration (AGENTS.md, section 4), not a constant of the rule. */
    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: the limit of a standard scooter is the configured one")
    void whenStandardLimitIsConfiguredAt3Km_thenStandardServesADeliveryAt2Point5Km() {
        ScooterTypeRule threeKmLimit = new ScooterTypeRule(km("3"));

        assertThat(threeKmLimit.serves(ScooterType.STANDARD, km("2.5"))).isTrue();
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: with the limit configured at 3 km, a standard scooter does not serve 3.01 km")
    void whenStandardLimitIsConfiguredAt3Km_thenStandardDoesNotServeADeliveryAt3Point01Km() {
        ScooterTypeRule threeKmLimit = new ScooterTypeRule(km("3"));

        assertThat(threeKmLimit.serves(ScooterType.STANDARD, km("3.01"))).isFalse();
    }
}
