package pt.ua.hipereats.application.port.out;

import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/**
 * A stored ticket with the names that people know it by (HE-62).
 *
 * @param storeName      the store of the scooter
 * @param technicianName the name of the technician, or their email when the account has no name; null
 *                       while the ticket is not assigned
 * @param scooterType    the type of the scooter, which sets its damage charge (BR11)
 */
public record TicketAtStore(
        MaintenanceTicket ticket, String storeName, String technicianName, ScooterType scooterType) {}
