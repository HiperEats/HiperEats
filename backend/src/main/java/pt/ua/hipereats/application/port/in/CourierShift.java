package pt.ua.hipereats.application.port.in;

import java.time.OffsetDateTime;

/** A shift as the courier sees it: start and end with the offset of Europe/Lisbon (HE-214). */
public record CourierShift(OffsetDateTime startsAt, OffsetDateTime endsAt) {
}
