package pt.ua.hipereats.application;

import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.CloseTicketUseCase;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicketNotFoundException;
import pt.ua.hipereats.domain.maintenance.TicketClosingForbiddenException;

/**
 * The assigned technician, or an operator, closes a maintenance ticket (HE-203): the ticket is resolved and its
 * scooter goes from maintenance to available (BR11).
 */
@Service
public class CloseTicketService implements CloseTicketUseCase {

    private final MaintenanceTicketRepository tickets;
    private final ScooterRepository scooters;
    private final UserAccountRepository accounts;
    private final Clock clock;

    public CloseTicketService(
            MaintenanceTicketRepository tickets,
            ScooterRepository scooters,
            UserAccountRepository accounts,
            Clock clock) {
        this.tickets = tickets;
        this.scooters = scooters;
        this.accounts = accounts;
        this.clock = clock;
    }

    @Override
    @Transactional
    public MaintenanceTicket close(long ticketId, String actorEmail) {
        MaintenanceTicket ticket =
                tickets.findAndLock(ticketId).orElseThrow(() -> new MaintenanceTicketNotFoundException(ticketId));
        UserAccount actor = accounts.findByEmail(UserAccount.normalizeEmail(actorEmail))
                .orElseThrow(() -> new TicketClosingForbiddenException(ticketId));
        if (!mayClose(actor, ticket)) {
            throw new TicketClosingForbiddenException(ticketId);
        }
        MaintenanceTicket resolved = ticket.resolve(clock.instant());
        Scooter scooter = scooters.findAndLock(ticket.scooterCode())
                .orElseThrow(() -> new ScooterNotFoundException(ticket.scooterCode()));
        scooters.update(scooter.returnFromMaintenance(), scooter.state());
        return tickets.save(resolved);
    }

    private static boolean mayClose(UserAccount actor, MaintenanceTicket ticket) {
        if (!actor.active()) {
            return false;
        }
        return actor.role() == Role.OPERATOR
                || (actor.role() == Role.TECHNICIAN
                        && actor.id() != null
                        && actor.id().equals(ticket.technicianId()));
    }
}
