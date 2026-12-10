package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaStatus;

/**
 * A ticket on the list of open tickets (HE-62).
 *
 * @param storeName      the store of the scooter
 * @param technicianName who the ticket is assigned to; null while nobody is
 * @param slaStatus      whether the ticket is at risk or breached when the list is read (BR16)
 */
public record OpenTicket(MaintenanceTicket ticket, String storeName, String technicianName, SlaStatus slaStatus) {}
