package pt.ua.hipereats.simulator.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;

/** A time of the day, such as the opening hours of the stores or a peak (HE-215). */
class TimeWindowTest {

    @Test
    void whenTheTimeIsFromTheStartToJustBeforeTheEnd_thenItIsInside() {
        TimeWindow peak = TimeWindow.parse("19:00-22:00");

        assertThat(peak.contains(LocalTime.of(19, 0))).isTrue();
        assertThat(peak.contains(LocalTime.of(21, 59, 59))).isTrue();
        assertThat(peak.contains(LocalTime.of(22, 0))).isFalse();
        assertThat(peak.contains(LocalTime.of(18, 59, 59))).isFalse();
    }

    @Test
    void whenTheTextIsNotAWindow_thenItIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> TimeWindow.parse("19:00"));
        assertThatIllegalArgumentException().isThrownBy(() -> TimeWindow.parse("22:00-19:00"));
    }
}
