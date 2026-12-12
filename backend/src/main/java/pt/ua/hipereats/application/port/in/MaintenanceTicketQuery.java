package pt.ua.hipereats.application.port.in;

import java.util.List;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** Inbound port: the maintenance tickets, for the operator to assign them (HE-202) and the technicians to close them (HE-203). */
public interface MaintenanceTicketQuery {

    /** Every ticket, in order of id. */
    List<MaintenanceTicket> listTickets();

    /**
     * The tickets a technician can close (HE-203), in order of id: those not resolved yet, which have no technician
     * or are assigned to this one. Empty when no account has this email.
     */
    List<MaintenanceTicket> listClosableBy(String technicianEmail);
}
