package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** Inbound port: an operator assigns a maintenance ticket to a technician (HE-202). */
public interface AssignTicketUseCase {

    /**
     * @return the ticket, assigned to the technician
     * @throws pt.ua.hipereats.domain.maintenance.MaintenanceTicketNotFoundException if there is no such ticket
     * @throws pt.ua.hipereats.domain.maintenance.TicketAlreadyResolvedException if the ticket is resolved
     * @throws pt.ua.hipereats.application.NotAnActiveTechnicianException if the account is not an active
     *         technician
     */
    MaintenanceTicket assign(long ticketId, long technicianId);
}
