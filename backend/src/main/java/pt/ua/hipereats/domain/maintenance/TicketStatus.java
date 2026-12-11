package pt.ua.hipereats.domain.maintenance;

/**
 * Where a maintenance ticket is: open, assigned to a technician (HE-202), or resolved. Closing a
 * ticket (HE-203) is what sets {@code RESOLVED}.
 */
public enum TicketStatus {
    OPEN,
    ASSIGNED,
    RESOLVED
}
