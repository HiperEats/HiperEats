package pt.ua.hipereats.domain.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SlaWarningRuleTest {

    private static final Instant DUE = Instant.parse("2026-12-10T14:00:00Z");

    @ParameterizedTest(name = "at {0} a ticket due at 14:00 is {1}")
    @Requirement("HE-62")
    @DisplayName("BR16: at risk from 30 min before the deadline, breached once the deadline has passed")
    @CsvSource({"13:29:00, ON_TIME", "13:29:59, ON_TIME", "13:30:00, AT_RISK", "14:00:00, AT_RISK", "14:00:01, BREACHED"
    })
    void whenTheDeadlineGetsNear_thenTheTicketIsMarked(String time, SlaStatus expected) {
        SlaWarningRule rule = new SlaWarningRule(Duration.ofMinutes(30));

        assertThat(rule.statusAt(Instant.parse("2026-12-10T" + time + "Z"), DUE))
                .isEqualTo(expected);
    }

    @Test
    @Requirement("HE-62")
    @DisplayName("BR16: the time of the warning is the configured one")
    void whenTheWarningIsConfiguredWithAnotherTime_thenTheRuleUsesIt() {
        SlaWarningRule rule = new SlaWarningRule(Duration.ofMinutes(10));

        assertThat(rule.statusAt(Instant.parse("2026-12-10T13:49:59Z"), DUE)).isEqualTo(SlaStatus.ON_TIME);
        assertThat(rule.statusAt(Instant.parse("2026-12-10T13:50:00Z"), DUE)).isEqualTo(SlaStatus.AT_RISK);
    }

    @ParameterizedTest
    @Requirement("HE-62")
    @DisplayName("BR16: a warning time that is zero or negative is refused")
    @ValueSource(longs = {0, -1})
    void whenTheWarningTimeIsNotPositive_thenItIsRefused(long minutes) {
        Duration warning = Duration.ofMinutes(minutes);

        assertThatThrownBy(() -> new SlaWarningRule(warning)).isInstanceOf(IllegalArgumentException.class);
    }
}
