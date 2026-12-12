package pt.ua.hipereats.domain.report;

import java.time.Instant;
import java.util.Objects;

/**
 * When a maintenance ticket was opened, when it is due (BR9) and when it was closed, for the KPIs (HE-484).
 *
 * @param resolvedAt null while the ticket is not closed
 */
public record TicketTimes(Instant openedAt, Instant dueAt, Instant resolvedAt) {

    public TicketTimes {
        Objects.requireNonNull(openedAt, "openedAt");
        Objects.requireNonNull(dueAt, "dueAt");
    }
}
