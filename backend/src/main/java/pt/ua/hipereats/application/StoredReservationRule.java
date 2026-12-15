package pt.ua.hipereats.application;

import java.time.Duration;
import java.time.Instant;
import pt.ua.hipereats.domain.booking.ReservationRule;

/**
 * BR5 with the validity the chain manager set (HE-483). A reservation keeps the validity in effect when it
 * was made: a later change does not shorten or extend it.
 */
public class StoredReservationRule extends ReservationRule {

    private final RulesOfUseService rules;

    public StoredReservationRule(RulesOfUseService rules) {
        super(Duration.ZERO);
        this.rules = rules;
    }

    @Override
    public Duration validity() {
        return Duration.ofMinutes(rules.get().reservationValidityMinutes());
    }

    @Override
    public boolean isValidAt(Instant reservedAt, Instant moment) {
        Duration validityWhenReserved =
                Duration.ofMinutes(rules.inEffectAt(reservedAt).reservationValidityMinutes());
        return !moment.isAfter(reservedAt.plus(validityWhenReserved));
    }
}
