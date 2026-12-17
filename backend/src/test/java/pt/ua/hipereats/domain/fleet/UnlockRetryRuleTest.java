package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.domain.fleet.UnlockRetryRule.Next;

class UnlockRetryRuleTest {

    private static final Instant SENT_AT = Instant.parse("2026-12-14T12:00:00Z");

    private final UnlockRetryRule rule = new UnlockRetryRule(Duration.ofSeconds(10), 3);

    private static UnlockCommand pending(int attempts) {
        return new UnlockCommand("cmd-1", "AV-01", SENT_AT, SENT_AT, attempts, UnlockCommandStatus.PENDING);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: no resend 9.9 s after an attempt with no acknowledgement")
    void whenTheAcknowledgementIsStillWithinItsWait_thenTheCommandIsNotResent() {
        assertThat(rule.next(pending(1), SENT_AT.plusMillis(9_900))).isEqualTo(Next.WAIT);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a second attempt 10 s after the first with no acknowledgement")
    void whenTenSecondsPassWithNoAcknowledgement_thenTheCommandIsResent() {
        assertThat(rule.next(pending(1), SENT_AT.plusSeconds(10))).isEqualTo(Next.RESEND);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a third attempt 10 s after the second with no acknowledgement")
    void whenTheSecondAttemptGetsNoAcknowledgement_thenTheCommandIsResentAgain() {
        assertThat(rule.next(pending(2), SENT_AT.plusSeconds(10))).isEqualTo(Next.RESEND);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: no fourth attempt; the command stays unacknowledged")
    void whenTheThirdAttemptGetsNoAcknowledgement_thenTheCommandIsGivenUp() {
        assertThat(rule.next(pending(3), SENT_AT.plusSeconds(10))).isEqualTo(Next.GIVE_UP);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the third attempt still waits 9.9 s for its acknowledgement")
    void whenTheThirdAttemptIsStillWithinItsWait_thenTheCommandIsNotGivenUp() {
        assertThat(rule.next(pending(3), SENT_AT.plusMillis(9_900))).isEqualTo(Next.WAIT);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the wait is counted from the last attempt: no resend 19.9 s after the first")
    void whenTheLastAttemptIsStillWithinItsWait_thenTheCommandIsNotResent() {
        UnlockCommand resent =
                new UnlockCommand("cmd-1", "AV-01", SENT_AT, SENT_AT.plusSeconds(10), 2, UnlockCommandStatus.PENDING);

        assertThat(rule.next(resent, SENT_AT.plusMillis(19_900))).isEqualTo(Next.WAIT);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the wait is counted from the last attempt: a resend 10 s after it")
    void whenTenSecondsPassAfterTheLastAttempt_thenTheCommandIsResent() {
        UnlockCommand resent =
                new UnlockCommand("cmd-1", "AV-01", SENT_AT, SENT_AT.plusSeconds(10), 2, UnlockCommandStatus.PENDING);

        assertThat(rule.next(resent, SENT_AT.plusSeconds(20))).isEqualTo(Next.RESEND);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the rule needs at least one attempt")
    void whenTheRuleHasNoAttempts_thenItIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> new UnlockRetryRule(Duration.ofSeconds(10), 0));
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the wait for the acknowledgement must be positive")
    void whenTheWaitIsNotPositive_thenTheRuleIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> new UnlockRetryRule(Duration.ZERO, 3));
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a command is sent at least once")
    void whenACommandHasNoAttempts_thenItIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(
                        () -> new UnlockCommand("cmd-1", "AV-01", SENT_AT, SENT_AT, 0, UnlockCommandStatus.PENDING));
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledged command is never resent")
    void whenTheCommandWasAcknowledged_thenItIsNotResent() {
        UnlockCommand acknowledged =
                new UnlockCommand("cmd-1", "AV-01", SENT_AT, SENT_AT, 1, UnlockCommandStatus.ACKNOWLEDGED);

        assertThat(rule.next(acknowledged, SENT_AT.plusSeconds(60))).isEqualTo(Next.WAIT);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a command given up is never resent")
    void whenTheCommandWasGivenUp_thenItIsNotResent() {
        UnlockCommand givenUp =
                new UnlockCommand("cmd-1", "AV-01", SENT_AT, SENT_AT, 3, UnlockCommandStatus.UNACKNOWLEDGED);

        assertThat(rule.next(givenUp, SENT_AT.plusSeconds(60))).isEqualTo(Next.WAIT);
    }
}
