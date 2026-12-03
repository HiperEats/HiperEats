package pt.ua.hipereats.domain.shift;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** BR3 with the shift of the Product Specification: 18:00 to 22:00, Europe/Lisbon. */
class ShiftTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 3);

    private static Instant at(String time) {
        return DAY.atTime(LocalTime.parse(time)).atZone(LISBON).toInstant();
    }

    private final Shift evening = new Shift(7L, at("18:00"), at("22:00"));

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: one minute before the shift starts is outside it")
    void whenItIs17Point59_thenTheCourierIsNotOnShift() {
        assertThat(evening.covers(at("17:59"))).isFalse();
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: the start of the shift is inside it")
    void whenItIs18Point00_thenTheCourierIsOnShift() {
        assertThat(evening.covers(at("18:00"))).isTrue();
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: one minute before the shift ends is inside it")
    void whenItIs21Point59_thenTheCourierIsOnShift() {
        assertThat(evening.covers(at("21:59"))).isTrue();
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: the end of the shift is outside it")
    void whenItIs22Point00_thenTheCourierIsNotOnShift() {
        assertThat(evening.covers(at("22:00"))).isFalse();
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: one minute before the shift starts, the shift is still to come")
    void whenItIs17Point59_thenTheShiftIsUpcoming() {
        assertThat(evening.statusAt(at("17:59"))).isEqualTo(ShiftStatus.UPCOMING);
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: at the start of the shift, the shift is in progress")
    void whenItIs18Point00_thenTheShiftIsCurrent() {
        assertThat(evening.statusAt(at("18:00"))).isEqualTo(ShiftStatus.CURRENT);
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: one minute before the shift ends, the shift is in progress")
    void whenItIs21Point59_thenTheShiftIsCurrent() {
        assertThat(evening.statusAt(at("21:59"))).isEqualTo(ShiftStatus.CURRENT);
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: at the end of the shift, the shift is over")
    void whenItIs22Point00_thenTheShiftIsPast() {
        assertThat(evening.statusAt(at("22:00"))).isEqualTo(ShiftStatus.PAST);
    }

    @Test
    @Requirement("HE-214")
    void whenTheShiftEndsBeforeItStarts_thenItIsRefused() {
        Instant start = at("18:00");
        Instant end = at("17:00");

        assertThatThrownBy(() -> new Shift(7L, start, end)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-214")
    void whenTheShiftEndsWhenItStarts_thenItIsRefused() {
        Instant start = at("18:00");

        assertThatThrownBy(() -> new Shift(7L, start, start)).isInstanceOf(IllegalArgumentException.class);
    }
}
