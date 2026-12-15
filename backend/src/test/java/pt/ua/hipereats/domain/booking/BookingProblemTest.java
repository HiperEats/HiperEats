package pt.ua.hipereats.domain.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The problem a courier reports with the scooter of their use is kept on the booking (HE-201). */
class BookingProblemTest {

    private static final Instant STARTED = Instant.parse("2026-12-14T19:00:00Z");

    private static Booking booking(BookingStatus status) {
        return new Booking(7L, 3L, "AV-01", status, "Rua Direita 10", BigDecimal.ONE, 9L, null, STARTED);
    }

    @Test
    @Requirement("HE-201")
    @DisplayName("BR8: a problem reported during a use is kept on it, and the use goes on")
    void whenTheCourierReportsAProblemDuringTheUse_thenTheUseKeepsItAndGoesOn() {
        Booking reported = booking(BookingStatus.IN_USE).reportProblem("The brakes are loose");

        assertThat(reported.problem()).isEqualTo("The brakes are loose");
        assertThat(reported.status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(reported.startedAt()).isEqualTo(STARTED);
    }

    @Test
    @Requirement("HE-201")
    void whenTheProblemHasSpacesAround_thenItIsKeptWithoutThem() {
        Booking reported = booking(BookingStatus.IN_USE).reportProblem("  The brakes are loose \n");

        assertThat(reported.problem()).isEqualTo("The brakes are loose");
    }

    @Test
    @Requirement("HE-201")
    void whenTheCourierReportsAgain_thenTheLatestReportIsKept() {
        Booking reported = booking(BookingStatus.IN_USE)
                .reportProblem("The brakes are loose")
                .reportProblem("A flat tyre");

        assertThat(reported.problem()).isEqualTo("A flat tyre");
    }

    @Test
    @Requirement("HE-201")
    void whenAUseWithAProblemEnds_thenTheEndedUseKeepsTheProblem() {
        Booking ended = booking(BookingStatus.IN_USE)
                .reportProblem("The brakes are loose")
                .end(STARTED.plusSeconds(60), BigDecimal.ZERO);

        assertThat(ended.problem()).isEqualTo("The brakes are loose");
    }

    @Test
    @Requirement("HE-201")
    void whenTheScooterReportsAFaultAfterTheProblem_thenTheUseKeepsBoth() {
        Booking both = booking(BookingStatus.IN_USE)
                .reportProblem("The brakes are loose")
                .reportFault("BRAKE");

        assertThat(both.problem()).isEqualTo("The brakes are loose");
        assertThat(both.faultCode()).isEqualTo("BRAKE");
    }

    @Test
    @Requirement("HE-201")
    void whenTheBookingIsAReservation_thenNoProblemCanBeReported() {
        Booking reservation = booking(BookingStatus.RESERVED);

        assertThatThrownBy(() -> reservation.reportProblem("The brakes are loose"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @Requirement("HE-201")
    void whenTheUseHasEnded_thenNoProblemCanBeReported() {
        Booking ended = booking(BookingStatus.ENDED);

        assertThatThrownBy(() -> ended.reportProblem("The brakes are loose")).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @Requirement("HE-201")
    @ValueSource(strings = {"", "   "})
    void whenTheProblemIsBlank_thenItIsRefused(String problem) {
        Booking use = booking(BookingStatus.IN_USE);

        assertThatThrownBy(() -> use.reportProblem(problem)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-201")
    void whenTheProblemHasTheMaximumLength_thenItIsKept() {
        String longest = "a".repeat(500);

        assertThat(booking(BookingStatus.IN_USE).reportProblem(longest).problem())
                .hasSize(500);
    }

    @Test
    @Requirement("HE-201")
    void whenTheProblemIsOneCharacterTooLong_thenItIsRefused() {
        Booking use = booking(BookingStatus.IN_USE);

        assertThatThrownBy(() -> use.reportProblem("a".repeat(501))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-201")
    void whenTheMaximumLengthHasSpacesAround_thenTheSpacesDoNotCount() {
        String longest = "a".repeat(500);

        assertThat(booking(BookingStatus.IN_USE)
                        .reportProblem("  " + longest + " ")
                        .problem())
                .isEqualTo(longest);
    }

    @Test
    @Requirement("HE-201")
    void whenOneCharacterTooLongHasSpacesAround_thenItIsStillRefused() {
        Booking use = booking(BookingStatus.IN_USE);

        assertThatThrownBy(() -> use.reportProblem(" " + "a".repeat(501) + " "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
