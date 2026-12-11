package pt.ua.hipereats.domain.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PeakWindowTest {

    private static final LocalTime START = LocalTime.of(11, 30);
    private static final LocalTime END = LocalTime.of(14, 30);

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({"11:29:59, false", "11:30:00, true", "14:29:59, true", "14:30:00, false"})
    @Requirement("HE-200")
    @DisplayName("BR9: a peak includes its start and excludes its end")
    void whenTheTimeIsAroundThePeak_thenOnlyTheStartAndWhatFollowsUntilTheEndIsPeak(LocalTime time, boolean peak) {
        PeakWindow window = new PeakWindow(START, END);

        assertThat(window.contains(time)).as("%s is peak", time).isEqualTo(peak);
    }

    @ParameterizedTest(name = "ends at {0}")
    @ValueSource(strings = {"11:29", "11:30"})
    @Requirement("HE-200")
    @DisplayName("BR9: a peak that does not end after it starts is refused")
    void whenThePeakDoesNotEndAfterItStarts_thenItIsRefused(LocalTime end) {
        assertThatIllegalArgumentException().as("11:30 to %s", end).isThrownBy(() -> new PeakWindow(START, end));
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: a peak is read from its start and end times")
    void whenThePeakIsWrittenAsStartAndEnd_thenItIsRead() {
        PeakWindow window = PeakWindow.parse("11:30-14:30");

        assertThat(window).isEqualTo(new PeakWindow(START, END));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "lunch", "11:30", "11:30-", "11:30-14:30-19:00", "11:30-25:00", "14:30-11:30"})
    @Requirement("HE-200")
    @DisplayName("BR9: a text that is not a peak is refused")
    void whenTheTextIsNotAPeak_thenItIsRefused(String text) {
        assertThatIllegalArgumentException().as("\"%s\"", text).isThrownBy(() -> PeakWindow.parse(text));
    }
}
