package pt.ua.hipereats.application.port.out;

import java.util.Optional;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** Outbound port: the maintenance tickets of the scooters (BR8). */
public interface MaintenanceTicketRepository {

    /** Stores a new ticket, or the changes of an existing one (same id), and returns it with its id. */
    MaintenanceTicket save(MaintenanceTicket ticket);

    /** The ticket with this id, if there is one. */
    Optional<MaintenanceTicket> findById(long id);
}
