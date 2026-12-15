package pt.ua.hipereats.application;

import java.time.Duration;
import java.time.Instant;
import pt.ua.hipereats.domain.booking.ReservationRule;

/**
 * BR5 with the validity the chain manager set (HE-483). The end of a reservation is kept when it is made
 * (see {@code Booking#reservedUntil}), so a later change does not shorten or extend it.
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

    /** The end of a reservation made at {@code reservedAt}, with the validity in effect then. */
    @Override
    public Instant validUntil(Instant reservedAt) {
        return reservedAt.plus(Duration.ofMinutes(rules.inEffectAt(reservedAt).reservationValidityMinutes()));
    }

    @Override
    public boolean isValidAt(Instant reservedAt, Instant moment) {
        return !moment.isAfter(validUntil(reservedAt));
    }
}
