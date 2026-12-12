package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.OpenTicket;
import pt.ua.hipereats.application.port.in.OpenTicketsQuery;
import pt.ua.hipereats.application.port.out.OpenTicketRepository;
import pt.ua.hipereats.application.port.out.TicketAtStore;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaWarningRule;

/**
 * The open tickets of the operator dashboard (HE-62): the ones closest to breaching the SLA first
 * (BR9), each marked when it is at risk or breached (BR16).
 */
@Service
public class OpenTicketsService implements OpenTicketsQuery {

    /** The earliest deadline first; of the same deadline, the ticket that has waited longest. */
    private static final Comparator<MaintenanceTicket> EARLIEST_DEADLINE_FIRST = Comparator.comparing(
                    MaintenanceTicket::dueAt)
            .thenComparing(MaintenanceTicket::openedAt)
            .thenComparing(MaintenanceTicket::id);

    private final OpenTicketRepository tickets;
    private final SlaWarningRule warningRule;
    private final Clock clock;

    public OpenTicketsService(OpenTicketRepository tickets, SlaWarningRule warningRule, Clock clock) {
        this.tickets = tickets;
        this.warningRule = warningRule;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OpenTicket> openTickets() {
        Instant now = clock.instant();
        return tickets.findNotResolved().stream()
                .sorted(Comparator.comparing(TicketAtStore::ticket, EARLIEST_DEADLINE_FIRST))
                .map(stored -> new OpenTicket(
                        stored.ticket(),
                        stored.storeName(),
                        stored.technicianName(),
                        warningRule.statusAt(now, stored.ticket().dueAt())))
                .toList();
    }
}
