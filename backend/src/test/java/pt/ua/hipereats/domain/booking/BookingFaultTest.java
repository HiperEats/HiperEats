package pt.ua.hipereats.domain.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The fault a scooter reports during a use is kept on the booking (HE-197). */
class BookingFaultTest {

    private static final Instant STARTED = Instant.parse("2026-12-10T19:00:00Z");

    private static Booking booking(BookingStatus status) {
        return new Booking(7L, 3L, "AV-01", status, "Rua Direita 10", BigDecimal.ONE, 9L, null, STARTED);
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a fault reported during a use is kept on it, and the use goes on")
    void whenAFaultIsReportedDuringAUse_thenTheUseKeepsItAndGoesOn() {
        Booking faulty = booking(BookingStatus.IN_USE).reportFault("BRAKE_FAULT");

        assertThat(faulty.faultCode()).isEqualTo("BRAKE_FAULT");
        assertThat(faulty.status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(faulty.startedAt()).isEqualTo(STARTED);
    }

    @Test
    @Requirement("HE-197")
    void whenAUseWithAFaultEnds_thenTheEndedUseKeepsTheFault() {
        Booking ended =
                booking(BookingStatus.IN_USE).reportFault("BRAKE_FAULT").end(STARTED.plusSeconds(60), BigDecimal.ZERO);

        assertThat(ended.faultCode()).isEqualTo("BRAKE_FAULT");
    }

    @Test
    @Requirement("HE-197")
    void whenTheBookingIsNotAUseInProgress_thenItCannotKeepAFault() {
        Booking reservation = booking(BookingStatus.RESERVED);

        assertThatThrownBy(() -> reservation.reportFault("BRAKE_FAULT")).isInstanceOf(IllegalStateException.class);
    }
}
