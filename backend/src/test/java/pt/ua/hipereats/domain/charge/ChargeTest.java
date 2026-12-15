package pt.ua.hipereats.domain.charge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The charges billed to the chain: the overtime of a use (HE-204, BR7) and a damaged or missing scooter (HE-205, BR11). */
class ChargeTest {

    private static final Instant AT = Instant.parse("2026-12-10T19:40:00Z");

    @Test
    @Requirement("HE-204")
    void whenAnOvertimeChargeIsCreated_thenItIsPendingWithItsUseAndAmount() {
        Charge charge = Charge.overtime(7L, new BigDecimal("2.00"), AT);

        assertThat(charge.id()).isNull();
        assertThat(charge.bookingId()).isEqualTo(7L);
        assertThat(charge.type()).isEqualTo(ChargeType.OVERTIME);
        assertThat(charge.amount()).isEqualByComparingTo("2.00");
        assertThat(charge.status()).isEqualTo(ChargeStatus.PENDING);
        assertThat(charge.stripeReference()).isNull();
        assertThat(charge.createdAt()).isEqualTo(AT);
    }

    @Test
    @Requirement("HE-204")
    void whenTheAmountIsNotPositive_thenNoChargeIsCreated() {
        assertThatThrownBy(() -> Charge.overtime(7L, BigDecimal.ZERO, AT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-204")
    void whenStripeAcceptsIt_thenTheChargeIsPaidWithTheStripeReference() {
        Charge paid = Charge.overtime(7L, new BigDecimal("2.00"), AT).paid("pi_test_123");

        assertThat(paid.status()).isEqualTo(ChargeStatus.PAID);
        assertThat(paid.stripeReference()).isEqualTo("pi_test_123");
    }

    @Test
    @Requirement("HE-204")
    void whenStripeRefusesOrDoesNotAnswer_thenTheChargeIsFailedWithoutReference() {
        Charge failed = Charge.overtime(7L, new BigDecimal("4.00"), AT).failed();

        assertThat(failed.status()).isEqualTo(ChargeStatus.FAILED);
        assertThat(failed.stripeReference()).isNull();
    }

    @Test
    @Requirement("HE-204")
    void whenAChargeIsStored_thenItKeepsItsAmountAndGetsItsId() {
        Charge stored = Charge.overtime(7L, new BigDecimal("2.00"), AT).withId(5L);

        assertThat(stored.id()).isEqualTo(5L);
        assertThat(stored.amount()).isEqualByComparingTo("2.00");
    }

    @Test
    @Requirement("HE-204")
    void whenAChargeHasFailed_thenItCannotBePaidAfterwards() {
        Charge failed = Charge.overtime(7L, new BigDecimal("4.00"), AT).failed();

        assertThatThrownBy(() -> failed.paid("pi_test_123")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a damage charge is pending, names its ticket and no use")
    void whenADamageChargeIsCreated_thenItIsPendingWithItsTicketAndNoUse() {
        Charge charge = Charge.damage(3L, new BigDecimal("600.00"), AT);

        assertThat(charge.id()).isNull();
        assertThat(charge.maintenanceTicketId()).isEqualTo(3L);
        assertThat(charge.bookingId()).isNull();
        assertThat(charge.type()).isEqualTo(ChargeType.DAMAGE);
        assertThat(charge.amount()).isEqualByComparingTo("600.00");
        assertThat(charge.status()).isEqualTo(ChargeStatus.PENDING);
        assertThat(charge.createdAt()).isEqualTo(AT);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a damage charge without its ticket is refused")
    void whenADamageChargeHasNoTicket_thenItIsRefused() {
        assertThatThrownBy(() -> new Charge(
                        null, null, null, ChargeType.DAMAGE, new BigDecimal("600.00"), ChargeStatus.PENDING, null, AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a damage charge is never linked to a use, so never to a courier")
    void whenADamageChargeNamesAUse_thenItIsRefused() {
        assertThatThrownBy(() -> new Charge(
                        null, 7L, 3L, ChargeType.DAMAGE, new BigDecimal("600.00"), ChargeStatus.PENDING, null, AT))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
