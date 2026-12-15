package pt.ua.hipereats.domain.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@Requirement("HE-32")
class BookingTest {

    private static final Instant NOW = Instant.parse("2026-12-07T19:40:00Z");

    @Test
    void whenAUseStartsRightAway_thenItKeepsTheAddressTheDistanceAndTheShift() {
        Booking use = Booking.startUse(3L, "AV-01", "Rua Direita 10", new BigDecimal("1.5"), 9L, NOW);

        assertThat(use.status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(use.courierId()).isEqualTo(3L);
        assertThat(use.scooterCode()).isEqualTo("AV-01");
        assertThat(use.deliveryAddress()).isEqualTo("Rua Direita 10");
        assertThat(use.deliveryDistanceKm()).isEqualByComparingTo("1.5");
        assertThat(use.shiftId()).isEqualTo(9L);
        assertThat(use.startedAt()).isEqualTo(NOW);
        assertThat(use.reservedAt()).isNull();
    }

    @Test
    void whenAReservationStartsItsUse_thenItIsInUseInTheCurrentShiftAndKeepsItsDelivery() {
        Booking reservation = new Booking(
                5L,
                3L,
                "AV-01",
                BookingStatus.RESERVED,
                "Rua Direita 10",
                new BigDecimal("1"),
                8L,
                NOW.minusSeconds(600),
                null);

        Booking use = reservation.startUse(9L, NOW);

        assertThat(use)
                .isEqualTo(new Booking(
                        5L,
                        3L,
                        "AV-01",
                        BookingStatus.IN_USE,
                        "Rua Direita 10",
                        new BigDecimal("1"),
                        9L,
                        NOW.minusSeconds(600),
                        NOW));
    }

    @Test
    void whenTheBookingIsAlreadyInUse_thenItsUseCannotStartAgain() {
        Booking use = Booking.startUse(3L, "AV-01", "Rua Direita 10", BigDecimal.ONE, 9L, NOW);

        assertThatThrownBy(() -> use.startUse(9L, NOW)).isInstanceOf(IllegalStateException.class);
    }

    @Requirement("HE-38")
    @Test
    @DisplayName("BR5: a cancelled reservation is cancelled and no longer holds its scooter")
    void whenAReservationIsCancelled_thenItIsCancelledAndNoLongerActive() {
        Booking reservation = Booking.reservation(3L, "AV-01", "Rua Direita 10", BigDecimal.ONE, 9L, NOW);

        Booking cancelled = reservation.cancel();

        assertThat(cancelled.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.isActive()).isFalse();
    }

    @Requirement("HE-38")
    @Test
    @DisplayName("BR5: a use in progress cannot be cancelled")
    void whenAUseIsInProgress_thenItCannotBeCancelled() {
        Booking use = Booking.startUse(3L, "AV-01", "Rua Direita 10", BigDecimal.ONE, 9L, NOW);

        assertThatThrownBy(use::cancel).isInstanceOf(IllegalStateException.class);
    }

    private static final Instant UNTIL = Instant.parse("2026-12-07T19:55:00Z");

    private static Booking reservationUntil() {
        return Booking.reservation(3L, "AV-01", "Rua Direita 10", new BigDecimal("1"), 8L, NOW, UNTIL);
    }

    @Test
    @Requirement("HE-483")
    void whenAReservationStartsItsUse_thenItKeepsItsKeptEnd() {
        assertThat(reservationUntil().startUse(9L, NOW.plusSeconds(60)).reservedUntil())
                .isEqualTo(UNTIL);
    }

    @Test
    @Requirement("HE-483")
    void whenAReservationExpires_thenItKeepsItsKeptEnd() {
        assertThat(reservationUntil().expire().reservedUntil()).isEqualTo(UNTIL);
    }

    @Test
    @Requirement("HE-483")
    void whenAReservationIsCancelled_thenItKeepsItsKeptEnd() {
        assertThat(reservationUntil().cancel().reservedUntil()).isEqualTo(UNTIL);
    }

    @Test
    @Requirement("HE-483")
    void whenALowBatteryIsAlertedInAUseFromAReservation_thenItKeepsItsKeptEnd() {
        Booking use = reservationUntil().startUse(9L, NOW.plusSeconds(60));

        assertThat(use.alertLowBattery(NOW.plusSeconds(120)).reservedUntil()).isEqualTo(UNTIL);
    }
}
