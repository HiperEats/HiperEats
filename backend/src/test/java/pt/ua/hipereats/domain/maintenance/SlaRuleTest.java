package pt.ua.hipereats.domain.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The SLA deadline of a maintenance ticket (BR9). Times are in Europe/Lisbon unless they end in Z. */
class SlaRuleTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final Duration PEAK = Duration.ofHours(2);
    private static final Duration OFF_PEAK = Duration.ofHours(8);
    private static final PeakWindow LUNCH = PeakWindow.parse("11:30-14:30");
    private static final PeakWindow DINNER = PeakWindow.parse("19:00-22:00");

    private final SlaRule rule = new SlaRule(List.of(LUNCH, DINNER), PEAK, OFF_PEAK, LISBON);

    private static Instant lisbon(LocalDateTime time) {
        return time.atZone(LISBON).toInstant();
    }

    private static void assertDeadline(SlaRule rule, LocalDateTime openedAt, LocalDateTime dueAt) {
        assertThat(rule.deadlineFor(lisbon(openedAt)))
                .as("opened at %s", openedAt)
                .isEqualTo(lisbon(dueAt));
    }

    @ParameterizedTest(name = "opened {0}: due {1}")
    @CsvSource({
        "2026-12-09T11:30, 2026-12-09T13:30",
        "2026-12-09T14:29, 2026-12-09T16:29",
        "2026-12-09T19:00, 2026-12-09T21:00",
        "2026-12-09T21:59, 2026-12-09T23:59"
    })
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket opened at peak is due 2 h later")
    void whenTheTicketIsOpenedAtPeak_thenItIsDueTwoHoursLater(LocalDateTime openedAt, LocalDateTime dueAt) {
        assertDeadline(rule, openedAt, dueAt);
    }

    @ParameterizedTest(name = "opened {0}: due {1}")
    @CsvSource({
        "2026-12-09T05:31, 2026-12-09T13:30",
        "2026-12-09T11:29, 2026-12-09T13:30",
        "2026-12-09T14:30, 2026-12-09T21:00",
        "2026-12-09T18:50, 2026-12-09T21:00",
        "2026-12-09T18:59, 2026-12-09T21:00"
    })
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket opened off-peak is due 2 h after the next peak starts when that is before 8 h")
    void whenTheNextPeakStartsSoon_thenTheTicketIsDueTwoHoursAfterItStarts(
            LocalDateTime openedAt, LocalDateTime dueAt) {
        assertDeadline(rule, openedAt, dueAt);
    }

    @ParameterizedTest(name = "opened {0}: due {1}")
    @CsvSource({
        "2026-12-09T03:00, 2026-12-09T11:00",
        "2026-12-09T05:29, 2026-12-09T13:29",
        "2026-12-09T05:30, 2026-12-09T13:30",
        "2026-12-09T22:00, 2026-12-10T06:00",
        "2026-12-31T23:59, 2027-01-01T07:59"
    })
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket opened off-peak is due 8 h later when the next peak is far")
    void whenTheNextPeakIsFar_thenTheTicketIsDueEightHoursLater(LocalDateTime openedAt, LocalDateTime dueAt) {
        assertDeadline(rule, openedAt, dueAt);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the next peak of a ticket opened after the last peak of the day is tomorrow's first")
    void whenTheNextPeakIsTomorrow_thenTheTicketIsDueTwoHoursAfterItStarts() {
        SlaRule nightPeak = new SlaRule(List.of(PeakWindow.parse("02:00-03:00")), PEAK, OFF_PEAK, LISBON);

        assertDeadline(nightPeak, LocalDateTime.parse("2026-12-09T22:00"), LocalDateTime.parse("2026-12-10T04:00"));
    }

    /** In summer Lisbon is one hour ahead of UTC: read in UTC, each of these times is on the other side of the peak. */
    @ParameterizedTest(name = "opened {0}: due {1}")
    @CsvSource({"2026-07-15T11:30, 2026-07-15T13:30", "2026-07-15T14:30, 2026-07-15T21:00"})
    @Requirement("HE-200")
    @DisplayName("BR9: the peaks are in Lisbon time in summer too")
    void whenTheTicketIsOpenedInSummer_thenThePeaksAreInLisbonTime(LocalDateTime openedAt, LocalDateTime dueAt) {
        assertDeadline(rule, openedAt, dueAt);
    }

    /** Opened at 22:00 in Lisbon; the clock then goes forward (due at 07:00) or back (due at 05:00). */
    @ParameterizedTest(name = "opened {0}: due {1}")
    @CsvSource({"2027-03-27T22:00:00Z, 2027-03-28T06:00:00Z", "2026-10-24T21:00:00Z, 2026-10-25T05:00:00Z"})
    @Requirement("HE-200")
    @DisplayName("BR9: the 8 h are elapsed time when the clock changes")
    void whenTheClockChangesBeforeTheDeadline_thenEightHoursHaveElapsed(Instant openedAt, Instant dueAt) {
        assertThat(rule.deadlineFor(openedAt)).as("opened at %s", openedAt).isEqualTo(dueAt);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the next peak is the earliest one, whatever the order of the peaks")
    void whenThePeaksAreGivenOutOfOrder_thenTheNextPeakIsTheEarliest() {
        SlaRule dinnerFirst = new SlaRule(List.of(DINNER, LUNCH), PEAK, OFF_PEAK, LISBON);

        assertDeadline(dinnerFirst, LocalDateTime.parse("2026-12-09T08:00"), LocalDateTime.parse("2026-12-09T13:30"));
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: an SLA without peaks is refused")
    void whenThereAreNoPeaks_thenTheRuleIsRefused() {
        List<PeakWindow> none = List.of();

        assertThatIllegalArgumentException().isThrownBy(() -> new SlaRule(none, PEAK, OFF_PEAK, LISBON));
    }
}
