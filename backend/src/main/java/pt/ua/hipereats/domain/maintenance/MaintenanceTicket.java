package pt.ua.hipereats.domain.maintenance;

import java.time.Instant;
import java.util.Objects;

/**
 * A maintenance ticket of a scooter (BR8), opened when a use ends with low battery or after a fault
 * (HE-34), when an available scooter reports a fault (HE-197), or when an operator or a technician sends
 * it to maintenance (HE-200). The technician (HE-202) and the closing (HE-203) come with their stories.
 *
 * @param id          null until the ticket is stored
 * @param faultCode   the fault the scooter reported; null unless the reason is {@link TicketReason#FAULT}
 * @param description what the operator wrote; null unless the reason is {@link TicketReason#OPERATOR_REPORT}
 * @param dueAt       the SLA deadline (BR9)
 * @param bookingId   the use that ended when the ticket was opened; null when the scooter was available
 */
public record MaintenanceTicket(
        Long id,
        String scooterCode,
        TicketReason reason,
        String faultCode,
        String description,
        TicketStatus status,
        Instant openedAt,
        Instant dueAt,
        Long bookingId) {

    /** The longest description of a ticket, in characters (an assumption of the team). */
    public static final int MAX_DESCRIPTION_LENGTH = 500;

    public MaintenanceTicket {
        Objects.requireNonNull(scooterCode, "scooterCode");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(openedAt, "openedAt");
        Objects.requireNonNull(dueAt, "dueAt");
        if ((reason == TicketReason.FAULT) != (faultCode != null)) {
            throw new IllegalArgumentException("A fault code is given only for a fault: " + reason + ", " + faultCode);
        }
        if ((reason == TicketReason.OPERATOR_REPORT) != (description != null)) {
            throw new IllegalArgumentException("A description is given only for an operator's report: " + reason);
        }
        if (description != null && (description.isBlank() || description.length() > MAX_DESCRIPTION_LENGTH)) {
            throw new IllegalArgumentException(
                    "A description has 1 to " + MAX_DESCRIPTION_LENGTH + " characters and is not blank");
        }
    }

    /** An open ticket for a scooter whose use ended at or below the alert level. */
    public static MaintenanceTicket lowBattery(String scooterCode, Instant at, Instant dueAt, long bookingId) {
        return new MaintenanceTicket(
                null, scooterCode, TicketReason.LOW_BATTERY, null, null, TicketStatus.OPEN, at, dueAt, bookingId);
    }

    /**
     * An open ticket for a scooter that reported a fault: during a use, opened when it ends (HE-34), or
     * while it was available (HE-197).
     *
     * @param bookingId the use that ended; null when the scooter was available
     */
    public static MaintenanceTicket fault(
            String scooterCode, String faultCode, Instant at, Instant dueAt, Long bookingId) {
        return new MaintenanceTicket(
                null, scooterCode, TicketReason.FAULT, faultCode, null, TicketStatus.OPEN, at, dueAt, bookingId);
    }

    /** An open ticket for a problem that an operator, or a technician, noticed in an available scooter. */
    public static MaintenanceTicket reportedByOperator(
            String scooterCode, String description, Instant at, Instant dueAt) {
        return new MaintenanceTicket(
                null, scooterCode, TicketReason.OPERATOR_REPORT, null, description, TicketStatus.OPEN, at, dueAt, null);
    }

    public MaintenanceTicket withId(long newId) {
        return new MaintenanceTicket(
                newId, scooterCode, reason, faultCode, description, status, openedAt, dueAt, bookingId);
    }
}
