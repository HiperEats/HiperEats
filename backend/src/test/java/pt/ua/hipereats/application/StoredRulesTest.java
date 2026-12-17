package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.RulesOfUseRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The rules the services use follow the rules of use the chain manager set (HE-483). */
class StoredRulesTest {

    private static final Instant BEFORE_CHANGE = Instant.parse("2026-12-15T09:00:00Z");
    private static final Instant CHANGE = Instant.parse("2026-12-15T10:00:00Z");

    /** The rules were 15 min and 15 % until 10:00, then 10 min and 20 %. */
    private final RulesOfUseRepository repository = new RulesOfUseRepository() {
        @Override
        public Optional<RulesOfUse> findInEffectAt(Instant moment) {
            return moment.isBefore(CHANGE) ? Optional.empty() : Optional.of(new RulesOfUse(10, 20));
        }

        @Override
        public void save(RulesOfUse rules, Instant changedAt) {
            throw new UnsupportedOperationException("not needed here");
        }
    };

    private final RulesOfUseService rules =
            new RulesOfUseService(repository, new RulesOfUse(15, 15), Clock.fixed(CHANGE, ZoneOffset.UTC));

    private final StoredReservationRule reservationRule = new StoredReservationRule(rules);
    private final StoredLowBatteryRule lowBatteryRule = new StoredLowBatteryRule(rules);

    @Test
    @Requirement("HE-483")
    @DisplayName("BR5: with a validity of 10 min, a use started 10 min after the reservation is accepted")
    void whenTheUseStartsAtTheNewValidity_thenTheReservationIsValid() {
        Instant reservedAt = CHANGE.plusSeconds(60);

        assertThat(reservationRule.isValidAt(reservedAt, reservedAt.plusSeconds(600)))
                .isTrue();
    }

    @Test
    @Requirement("HE-483")
    @DisplayName("BR5: with a validity of 10 min, a use started 10 min 1 s after the reservation is refused")
    void whenTheUseStartsOneSecondAfterTheNewValidity_thenTheReservationIsExpired() {
        Instant reservedAt = CHANGE.plusSeconds(60);

        assertThat(reservationRule.isValidAt(reservedAt, reservedAt.plusSeconds(601)))
                .isFalse();
    }

    @Test
    @Requirement("HE-483")
    @DisplayName("BR5: a reservation made before the change keeps its validity of 15 min")
    void whenTheReservationWasMadeBeforeTheChange_thenItKeepsItsOldValidity() {
        assertThat(reservationRule.isValidAt(BEFORE_CHANGE, BEFORE_CHANGE.plusSeconds(900)))
                .isTrue();
        assertThat(reservationRule.isValidAt(BEFORE_CHANGE, BEFORE_CHANGE.plusSeconds(901)))
                .isFalse();
    }

    @Test
    @Requirement("HE-483")
    @DisplayName("BR5: a reservation made with 10 min ends 10 min later, the validity in effect when it is made")
    void whenAReservationIsMade_thenItEndsAtTheValidityInEffectThen() {
        assertThat(reservationRule.validUntil(CHANGE.plusSeconds(60))).isEqualTo(CHANGE.plusSeconds(660));
        assertThat(reservationRule.validUntil(BEFORE_CHANGE)).isEqualTo(BEFORE_CHANGE.plusSeconds(900));
    }

    @Test
    @Requirement("HE-483")
    @DisplayName("BR5: a rules change that commits after the reservation was saved does not shorten it")
    void whenTheRulesChangeIsCommittedAfterTheReservation_thenTheReservationKeepsItsEnd() {
        // The reservation was saved at 09:59 with 15 min; the change, stamped 09:58 but committed later, now
        // reads as in effect at 09:59: a lookup by time would give 10 min, the kept end still gives 15.
        Instant reservedAt = CHANGE.minusSeconds(60);
        Booking reservation = Booking.reservation(
                1L, "AV-01", "Rua Direita 10", BigDecimal.ONE, 1L, reservedAt, reservedAt.plusSeconds(900));
        RulesOfUseRepository lateCommit = new RulesOfUseRepository() {
            @Override
            public Optional<RulesOfUse> findInEffectAt(Instant moment) {
                return Optional.of(new RulesOfUse(10, 20));
            }

            @Override
            public void save(RulesOfUse rules, Instant changedAt) {
                throw new UnsupportedOperationException("not needed here");
            }
        };
        StoredReservationRule rule = new StoredReservationRule(
                new RulesOfUseService(lateCommit, new RulesOfUse(15, 15), Clock.fixed(CHANGE, ZoneOffset.UTC)));

        assertThat(rule.isValidAt(reservation, reservedAt.plusSeconds(900))).isTrue();
        assertThat(rule.isValidAt(reservation, reservedAt.plusSeconds(901))).isFalse();
    }

    @Test
    @Requirement("HE-483")
    @DisplayName("BR5: a reservation made before its end was kept is judged by the validity in effect when made")
    void whenTheReservationHasNoKeptEnd_thenItIsJudgedByItsTime() {
        Booking old = Booking.reservation(1L, "AV-01", "Rua Direita 10", BigDecimal.ONE, 1L, BEFORE_CHANGE);

        assertThat(reservationRule.isValidAt(old, BEFORE_CHANGE.plusSeconds(900)))
                .isTrue();
        assertThat(reservationRule.isValidAt(old, BEFORE_CHANGE.plusSeconds(901)))
                .isFalse();
    }

    @Test
    @Requirement("HE-483")
    @DisplayName("BR8: with an alert level of 20 %, a battery at 20 % is low")
    void whenTheBatteryIsAtTheNewAlertLevel_thenItIsLow() {
        assertThat(lowBatteryRule.isLow(20)).isTrue();
    }

    @Test
    @Requirement("HE-483")
    @DisplayName("BR8: with an alert level of 20 %, a battery at 21 % is not low")
    void whenTheBatteryIsAboveTheNewAlertLevel_thenItIsNotLow() {
        assertThat(lowBatteryRule.isLow(21)).isFalse();
    }
}
