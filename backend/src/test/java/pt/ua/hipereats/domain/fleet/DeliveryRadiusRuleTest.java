package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@Requirement("HE-32")
class DeliveryRadiusRuleTest {

    private final DeliveryRadiusRule rule = new DeliveryRadiusRule(new BigDecimal("3"));

    @Test
    @DisplayName("BR2: a delivery exactly at the radius (3.00 km) is accepted")
    void whenDeliveryIsAtTheRadius_thenItIsCovered() {
        assertThat(rule.covers(new BigDecimal("3.00"))).isTrue();
    }

    @Test
    @DisplayName("BR2: a delivery just beyond the radius (3.01 km) is refused")
    void whenDeliveryIsBeyondTheRadius_thenItIsNotCovered() {
        assertThat(rule.covers(new BigDecimal("3.01"))).isFalse();
    }
}
