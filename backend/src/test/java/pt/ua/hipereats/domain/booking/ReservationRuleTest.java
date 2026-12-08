package pt.ua.hipereats.domain.booking;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@Requirement("HE-32")
class ReservationRuleTest {

    private static final Instant RESERVED_AT = Instant.parse("2026-12-07T19:00:00Z");

    private final ReservationRule rule = new ReservationRule(Duration.ofMinutes(15));

    @Test
    @DisplayName("BR5: a reservation is still valid at the end of its validity (15 min)")
    void whenTheValidityEndsNow_thenTheReservationIsStillValid() {
        assertThat(rule.isValidAt(RESERVED_AT, RESERVED_AT.plus(Duration.ofMinutes(15))))
                .isTrue();
    }

    @Test
    @DisplayName("BR5: a reservation has expired one second after its validity")
    void whenTheValidityEndedASecondAgo_thenTheReservationHasExpired() {
        assertThat(rule.isValidAt(
                        RESERVED_AT, RESERVED_AT.plus(Duration.ofMinutes(15)).plusSeconds(1)))
                .isFalse();
    }
}
