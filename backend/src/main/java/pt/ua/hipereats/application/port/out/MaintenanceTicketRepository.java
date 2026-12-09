package pt.ua.hipereats.application.port.out;

import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** Outbound port: the maintenance tickets of the scooters (BR8). */
public interface MaintenanceTicketRepository {

    /** Stores a new ticket and returns it with its id. */
    MaintenanceTicket save(MaintenanceTicket ticket);
}
