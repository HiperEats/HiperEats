package pt.ua.hipereats.application.port.in;

import java.util.List;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** Inbound port: the maintenance tickets, for the operator to choose which one to assign (HE-202). */
public interface MaintenanceTicketQuery {

    /** Every ticket, in order of id. */
    List<MaintenanceTicket> listTickets();
}
