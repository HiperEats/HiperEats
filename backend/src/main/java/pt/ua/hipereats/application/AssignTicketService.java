package pt.ua.hipereats.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.AssignTicketUseCase;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicketNotFoundException;

/**
 * An operator assigns a maintenance ticket to a technician (HE-202). The technician must be an active
 * account of the role TECHNICIAN; their store does not limit the tickets they take (team decision of 1 Dec).
 */
@Service
public class AssignTicketService implements AssignTicketUseCase {

    private final MaintenanceTicketRepository tickets;
    private final UserAccountRepository accounts;

    public AssignTicketService(MaintenanceTicketRepository tickets, UserAccountRepository accounts) {
        this.tickets = tickets;
        this.accounts = accounts;
    }

    @Override
    @Transactional
    public MaintenanceTicket assign(long ticketId, long technicianId) {
        MaintenanceTicket ticket =
                tickets.findAndLock(ticketId).orElseThrow(() -> new MaintenanceTicketNotFoundException(ticketId));
        UserAccount technician =
                accounts.findById(technicianId).orElseThrow(() -> new NotAnActiveTechnicianException(technicianId));
        if (technician.role() != Role.TECHNICIAN || !technician.active()) {
            throw new NotAnActiveTechnicianException(technicianId);
        }
        return tickets.save(ticket.assignTo(technicianId));
    }
}
