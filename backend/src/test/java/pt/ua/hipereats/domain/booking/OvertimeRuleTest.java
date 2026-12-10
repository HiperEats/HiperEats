package pt.ua.hipereats.domain.booking;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OvertimeRuleTest {

    private static final Instant NINE = Instant.parse("2026-12-09T09:00:00Z");

    private final OvertimeRule rule = new OvertimeRule(
            Duration.ofHours(4), Duration.ofMinutes(15), Duration.ofMinutes(15), new BigDecimal("2.00"));

    @ParameterizedTest(name = "{0} min of overtime: {1} EUR")
    @Requirement("HE-34")
    @CsvSource({"0, 0.00", "15, 0.00", "16, 2.00", "30, 2.00", "31, 4.00", "45, 4.00", "46, 6.00"})
    @DisplayName("BR7: grace of 15 min, then 2 EUR per started 15 min")
    void whenTheUseHasThisOvertime_thenTheChainIsChargedPerStartedPeriodAfterTheGrace(long minutes, String charge) {
        assertThat(rule.charge(Duration.ofMinutes(minutes))).isEqualByComparingTo(charge);
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR7: one second past the grace starts a period")
    void whenTheOvertimeIsOneSecondPastTheGrace_thenOnePeriodIsCharged() {
        assertThat(rule.charge(Duration.ofMinutes(15).plusSeconds(1))).isEqualByComparingTo("2.00");
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR7: the charge has 2 decimals")
    void whenTheChargeIsComputed_thenItHasTwoDecimals() {
        assertThat(rule.charge(Duration.ofMinutes(16)).scale()).isEqualTo(2);
        assertThat(rule.charge(Duration.ZERO).scale()).isEqualTo(2);
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR7: no overtime within the maximum use and the shift")
    void whenTheUseEndsWithinTheMaximumAndTheShift_thenThereIsNoOvertime() {
        Instant shiftEnd = NINE.plus(Duration.ofHours(6));

        assertThat(rule.overtime(NINE, shiftEnd, NINE.plus(Duration.ofHours(4))))
                .isZero();
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR7: overtime counts from the maximum use duration when it comes first")
    void whenTheMaximumUseComesBeforeTheEndOfTheShift_thenOvertimeCountsFromIt() {
        Instant shiftEnd = NINE.plus(Duration.ofHours(6));
        Instant ended = NINE.plus(Duration.ofHours(4)).plus(Duration.ofMinutes(16));

        assertThat(rule.overtime(NINE, shiftEnd, ended)).isEqualTo(Duration.ofMinutes(16));
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR7: overtime counts from the end of the shift when it comes first")
    void whenTheShiftEndsBeforeTheMaximumUse_thenOvertimeCountsFromTheEndOfTheShift() {
        Instant shiftEnd = NINE.plus(Duration.ofHours(1));
        Instant ended = shiftEnd.plus(Duration.ofMinutes(31));

        assertThat(rule.overtime(NINE, shiftEnd, ended)).isEqualTo(Duration.ofMinutes(31));
    }
}
