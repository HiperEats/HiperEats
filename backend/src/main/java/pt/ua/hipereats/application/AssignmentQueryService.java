package pt.ua.hipereats.application;

import java.util.List;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.MaintenanceTicketQuery;
import pt.ua.hipereats.application.port.in.TechnicianQuery;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/** What the operator reads to assign a maintenance ticket (HE-202): the tickets and the active technicians. */
@Service
public class AssignmentQueryService implements MaintenanceTicketQuery, TechnicianQuery {

    private final MaintenanceTicketRepository tickets;
    private final UserAccountRepository accounts;

    public AssignmentQueryService(MaintenanceTicketRepository tickets, UserAccountRepository accounts) {
        this.tickets = tickets;
        this.accounts = accounts;
    }

    @Override
    public List<MaintenanceTicket> listTickets() {
        return tickets.findAll();
    }

    @Override
    public List<MaintenanceTicket> listClosableBy(String technicianEmail) {
        return accounts.findByEmail(UserAccount.normalizeEmail(technicianEmail))
                .map(technician -> tickets.findAll().stream()
                        .filter(ticket -> ticket.status() != TicketStatus.RESOLVED)
                        .filter(ticket -> ticket.technicianId() == null
                                || ticket.technicianId().equals(technician.id()))
                        .toList())
                .orElse(List.of());
    }

    @Override
    public List<UserAccount> activeTechnicians() {
        return accounts.findAll().stream()
                .filter(account -> account.role() == Role.TECHNICIAN && account.active())
                .toList();
    }
}
