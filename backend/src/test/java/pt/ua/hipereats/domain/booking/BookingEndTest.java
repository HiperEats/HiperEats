package pt.ua.hipereats.domain.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BookingEndTest {

    private static final Instant STARTED = Instant.parse("2026-12-09T19:00:00Z");
    private static final Instant ENDED = Instant.parse("2026-12-09T19:40:00Z");

    private static Booking use() {
        return new Booking(7L, 3L, "AV-01", BookingStatus.IN_USE, "Rua Direita 10", BigDecimal.ONE, 9L, null, STARTED);
    }

    @Test
    @Requirement("HE-34")
    void whenAUseEnds_thenItIsEndedWithItsTimeAndChargeAndKeepsTheRest() {
        Booking ended = use().end(ENDED, new BigDecimal("2.00"));

        assertThat(ended)
                .isEqualTo(new Booking(
                        7L,
                        3L,
                        "AV-01",
                        BookingStatus.ENDED,
                        "Rua Direita 10",
                        BigDecimal.ONE,
                        9L,
                        null,
                        STARTED,
                        ENDED,
                        new BigDecimal("2.00")));
    }

    @Test
    @Requirement("HE-34")
    void whenAUseEnds_thenItNoLongerHoldsItsScooter() {
        assertThat(use().end(ENDED, BigDecimal.ZERO).isActive()).isFalse();
    }

    @Test
    @Requirement("HE-34")
    void whenTheBookingIsAReservation_thenItCannotEndAsAUse() {
        Booking reservation = new Booking(
                7L, 3L, "AV-01", BookingStatus.RESERVED, "Rua Direita 10", BigDecimal.ONE, 9L, STARTED, null);

        assertThatThrownBy(() -> reservation.end(ENDED, BigDecimal.ZERO)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @Requirement("HE-34")
    void whenTheUseHasAlreadyEnded_thenItCannotEndAgain() {
        Booking ended = use().end(ENDED, BigDecimal.ZERO);

        assertThatThrownBy(() -> ended.end(ENDED, BigDecimal.ZERO)).isInstanceOf(IllegalStateException.class);
    }
}
