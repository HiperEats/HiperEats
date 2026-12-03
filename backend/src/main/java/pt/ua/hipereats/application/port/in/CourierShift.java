package pt.ua.hipereats.application.port.in;

import java.time.OffsetDateTime;
import pt.ua.hipereats.domain.shift.ShiftStatus;

/**
 * A shift as the courier sees it: start and end with the offset of Europe/Lisbon (HE-214), and
 * whether it is over, in progress or still to come by the platform clock.
 */
public record CourierShift(OffsetDateTime startsAt, OffsetDateTime endsAt, ShiftStatus status) {
}
