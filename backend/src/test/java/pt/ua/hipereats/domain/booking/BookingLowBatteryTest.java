package pt.ua.hipereats.domain.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The low-battery alert of a use is kept on its booking, once (HE-199, BR8). */
class BookingLowBatteryTest {

    private static final Instant STARTED = Instant.parse("2026-12-13T19:00:00Z");
    private static final Instant FIRST_LOW = STARTED.plusSeconds(600);

    private static Booking booking(BookingStatus status) {
        return new Booking(7L, 3L, "AV-01", status, "Rua Direita 10", BigDecimal.ONE, 9L, null, STARTED);
    }

    @Test
    @Requirement("HE-199")
    void whenAUseStarts_thenItHasNoLowBatteryAlert() {
        Booking use = booking(BookingStatus.IN_USE);

        assertThat(use.hasLowBatteryAlert()).isFalse();
        assertThat(use.lowBatteryAt()).isNull();
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: the low-battery alert of a use keeps the time it was raised, and the use goes on")
    void whenTheBatteryOfAUseIsLow_thenTheUseKeepsTheAlertAndGoesOn() {
        Booking alerted = booking(BookingStatus.IN_USE).alertLowBattery(FIRST_LOW);

        assertThat(alerted.hasLowBatteryAlert()).isTrue();
        assertThat(alerted.lowBatteryAt()).isEqualTo(FIRST_LOW);
        assertThat(alerted.status()).isEqualTo(BookingStatus.IN_USE);
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: the low-battery alert is raised once per use")
    void whenTheBatteryIsLowAgain_thenTheUseKeepsTheFirstAlert() {
        Booking alerted = booking(BookingStatus.IN_USE).alertLowBattery(FIRST_LOW);

        Booking again = alerted.alertLowBattery(FIRST_LOW.plusSeconds(60));

        assertThat(again).isEqualTo(alerted);
    }

    @Test
    @Requirement("HE-199")
    void whenAUseWithALowBatteryAlertEnds_thenTheEndedUseKeepsTheAlert() {
        Booking ended = booking(BookingStatus.IN_USE)
                .alertLowBattery(FIRST_LOW)
                .end(FIRST_LOW.plusSeconds(60), BigDecimal.ZERO);

        assertThat(ended.lowBatteryAt()).isEqualTo(FIRST_LOW);
    }

    @Test
    @Requirement("HE-199")
    void whenAUseWithALowBatteryAlertReportsAFault_thenItKeepsTheAlert() {
        Booking faulty =
                booking(BookingStatus.IN_USE).alertLowBattery(FIRST_LOW).reportFault("BRAKE_FAULT");

        assertThat(faulty.lowBatteryAt()).isEqualTo(FIRST_LOW);
        assertThat(faulty.withId(8L).lowBatteryAt()).isEqualTo(FIRST_LOW);
    }

    @Test
    @Requirement("HE-199")
    void whenTheBookingIsNotAUseInProgress_thenItCannotKeepALowBatteryAlert() {
        Booking reservation = booking(BookingStatus.RESERVED);

        assertThatThrownBy(() -> reservation.alertLowBattery(FIRST_LOW)).isInstanceOf(IllegalStateException.class);
    }
}
