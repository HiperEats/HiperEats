package pt.ua.hipereats.domain.maintenance;

import java.time.Instant;
import java.util.Objects;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * A maintenance ticket of a scooter (BR8), opened when a use ends with low battery or after a fault
 * (HE-34), when an available scooter reports a fault (HE-197), or when an operator or a technician sends
 * it to maintenance (HE-200). An operator assigns it to a technician (HE-202). The closing (HE-203)
 * comes with its story.
 *
 * @param id           null until the ticket is stored
 * @param faultCode    the fault the scooter reported; null unless the reason is {@link TicketReason#FAULT}
 * @param description  what the operator or the courier wrote; null unless the reason is {@link
 *                     TicketReason#OPERATOR_REPORT} or {@link TicketReason#COURIER_REPORT}
 * @param dueAt        the SLA deadline (BR9)
 * @param bookingId    the use that ended when the ticket was opened; null when the scooter was available
 * @param technicianId the account of the technician the ticket is assigned to; null while it is open
 * @param resolvedAt   the moment the ticket was closed (HE-203); null until then
 * @param damage       what the technician recorded about the scooter when closing it (BR11); NONE until then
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
        Long bookingId,
        Long technicianId,
        Instant resolvedAt,
        TicketDamage damage) {

    /** The longest description of a ticket, in characters (an assumption of the team). */
    public static final int MAX_DESCRIPTION_LENGTH = 500;

    public MaintenanceTicket {
        Objects.requireNonNull(scooterCode, "scooterCode");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(openedAt, "openedAt");
        Objects.requireNonNull(dueAt, "dueAt");
        Objects.requireNonNull(damage, "damage");
        if ((reason == TicketReason.FAULT) != (faultCode != null)) {
            throw new IllegalArgumentException("A fault code is given only for a fault: " + reason + ", " + faultCode);
        }
        if (status == TicketStatus.OPEN && technicianId != null) {
            throw new IllegalArgumentException("An open ticket has no technician: " + technicianId);
        }
        if (status == TicketStatus.ASSIGNED && technicianId == null) {
            throw new IllegalArgumentException("An assigned ticket needs a technician");
        }
        if (reason.isReport() != (description != null)) {
            throw new IllegalArgumentException("A description is given only for a report: " + reason);
        }
        if (description != null && (description.isBlank() || description.length() > MAX_DESCRIPTION_LENGTH)) {
            throw new IllegalArgumentException(
                    "A description has 1 to " + MAX_DESCRIPTION_LENGTH + " characters and is not blank");
        }
    }

    /** A ticket without a closing time, as the tickets were before HE-203 kept it. */
    public MaintenanceTicket(
            Long id,
            String scooterCode,
            TicketReason reason,
            String faultCode,
            String description,
            TicketStatus status,
            Instant openedAt,
            Instant dueAt,
            Long bookingId,
            Long technicianId) {
        this(
                id,
                scooterCode,
                reason,
                faultCode,
                description,
                status,
                openedAt,
                dueAt,
                bookingId,
                technicianId,
                null,
                TicketDamage.NONE);
    }

    /** An open ticket for a scooter whose use ended at or below the alert level. */
    public static MaintenanceTicket lowBattery(String scooterCode, Instant at, Instant dueAt, long bookingId) {
        return new MaintenanceTicket(
                null, scooterCode, TicketReason.LOW_BATTERY, null, null, TicketStatus.OPEN, at, dueAt, bookingId, null);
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
                null, scooterCode, TicketReason.FAULT, faultCode, null, TicketStatus.OPEN, at, dueAt, bookingId, null);
    }

    /** An open ticket for a problem that an operator, or a technician, noticed in an available scooter. */
    public static MaintenanceTicket reportedByOperator(
            String scooterCode, String description, Instant at, Instant dueAt) {
        return new MaintenanceTicket(
                null,
                scooterCode,
                TicketReason.OPERATOR_REPORT,
                null,
                description,
                TicketStatus.OPEN,
                at,
                dueAt,
                null,
                null);
    }

    /**
     * An open ticket for a problem the courier reported during the use, opened when the use ends
     * (HE-201, BR8).
     */
    public static MaintenanceTicket reportedByCourier(
            String scooterCode, String description, Instant at, Instant dueAt, long bookingId) {
        return new MaintenanceTicket(
                null,
                scooterCode,
                TicketReason.COURIER_REPORT,
                null,
                description,
                TicketStatus.OPEN,
                at,
                dueAt,
                bookingId,
                null);
    }

    /**
     * The same ticket assigned to this technician (HE-202). An open ticket and an assigned one can be
     * assigned, also to another technician; a resolved one cannot.
     *
     * @throws TicketAlreadyResolvedException if the ticket is resolved
     */
    public MaintenanceTicket assignTo(long technician) {
        if (status == TicketStatus.RESOLVED) {
            throw new TicketAlreadyResolvedException(id);
        }
        return new MaintenanceTicket(
                id,
                scooterCode,
                reason,
                faultCode,
                description,
                TicketStatus.ASSIGNED,
                openedAt,
                dueAt,
                bookingId,
                technician);
    }

    /**
     * The same ticket closed at this instant (HE-203): it is RESOLVED and keeps its technician, if it has one.
     *
     * @throws TicketAlreadyResolvedException if the ticket is resolved
     */
    public MaintenanceTicket resolve(Instant at, TicketDamage damage) {
        if (status == TicketStatus.RESOLVED) {
            throw new TicketAlreadyResolvedException(id);
        }
        return new MaintenanceTicket(
                id,
                scooterCode,
                reason,
                faultCode,
                description,
                TicketStatus.RESOLVED,
                openedAt,
                dueAt,
                bookingId,
                technicianId,
                at,
                damage);
    }

    /**
     * BR9: whether the ticket was closed after its deadline. A ticket closed exactly at its deadline is not
     * breached. An open ticket has not been closed, so it is not closed after its deadline either.
     */
    public boolean isClosedAfterDeadline() {
        return resolvedAt != null && resolvedAt.isAfter(dueAt);
    }

    /**
     * HE-203, BR11: whether this account may close the ticket. An active operator may close any ticket. An active
     * technician may close one that no technician is assigned to, or one assigned to them; a ticket assigned to
     * another technician is not theirs. Nobody else may close it, and nobody inactive.
     */
    public boolean isClosableBy(UserAccount actor) {
        if (!actor.active()) {
            return false;
        }
        return actor.role() == Role.OPERATOR
                || (actor.role() == Role.TECHNICIAN
                        && (technicianId == null
                                || (actor.id() != null && actor.id().equals(technicianId))));
    }

    public MaintenanceTicket withId(long newId) {
        return new MaintenanceTicket(
                newId,
                scooterCode,
                reason,
                faultCode,
                description,
                status,
                openedAt,
                dueAt,
                bookingId,
                technicianId,
                resolvedAt,
                damage);
    }
}
