package pt.ua.hipereats.domain.shift;

import java.time.Instant;
import java.util.Objects;

/**
 * A shift of a courier (HE-214). Shifts are loaded as data: shift planning is out of scope.
 *
 * @param courierId the account of the courier
 * @param startsAt  when the shift starts
 * @param endsAt    when it ends, after it starts
 */
public record Shift(long courierId, Instant startsAt, Instant endsAt) {

    public Shift {
        Objects.requireNonNull(startsAt, "startsAt");
        Objects.requireNonNull(endsAt, "endsAt");
        if (!endsAt.isAfter(startsAt)) {
            throw new IllegalArgumentException("A shift ends after it starts: " + startsAt + " to " + endsAt);
        }
    }

    /** BR3: a moment is inside the shift from its start, included, to its end, excluded. */
    public boolean covers(Instant moment) {
        return statusAt(moment) == ShiftStatus.CURRENT;
    }

    /** Whether the shift is over, in progress or still to come at this moment, with the bounds of BR3. */
    public ShiftStatus statusAt(Instant moment) {
        if (moment.isBefore(startsAt)) {
            return ShiftStatus.UPCOMING;
        }
        return moment.isBefore(endsAt) ? ShiftStatus.CURRENT : ShiftStatus.PAST;
    }
}
