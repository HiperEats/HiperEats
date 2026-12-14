package pt.ua.hipereats.domain.maintenance;

/** Why a maintenance ticket was opened (BR8). */
public enum TicketReason {
    /** The scooter ended a use at or below the low-battery alert level. */
    LOW_BATTERY,
    /** The scooter reported a fault. */
    FAULT,
    /** An operator, or a technician, noticed a problem. */
    OPERATOR_REPORT,
    /** The courier reported a problem with the scooter during the use (HE-201). */
    COURIER_REPORT
}
