package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.OpenTicket;
import pt.ua.hipereats.application.port.in.OpenTicketsQuery;
import pt.ua.hipereats.application.port.out.OpenTicketRepository;
import pt.ua.hipereats.application.port.out.TicketAtStore;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.charge.DamageRule;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaWarningRule;

/**
 * The open tickets of the operator dashboard (HE-62): the ones closest to breaching the SLA first
 * (BR9), each marked when it is at risk or breached (BR16), and each saying whether the caller can close it
 * (HE-203).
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
    private final UserAccountRepository accounts;
    private final DamageRule damageRule;

    public OpenTicketsService(
            OpenTicketRepository tickets,
            SlaWarningRule warningRule,
            Clock clock,
            UserAccountRepository accounts,
            DamageRule damageRule) {
        this.tickets = tickets;
        this.warningRule = warningRule;
        this.clock = clock;
        this.accounts = accounts;
        this.damageRule = damageRule;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OpenTicket> openTickets(String actorEmail) {
        Instant now = clock.instant();
        Optional<UserAccount> actor = accounts.findByEmail(UserAccount.normalizeEmail(actorEmail));
        return tickets.findNotResolved().stream()
                .sorted(Comparator.comparing(TicketAtStore::ticket, EARLIEST_DEADLINE_FIRST))
                .map(stored -> new OpenTicket(
                        stored.ticket(),
                        stored.storeName(),
                        stored.technicianName(),
                        warningRule.statusAt(now, stored.ticket().dueAt()),
                        actor.map(stored.ticket()::isClosableBy).orElse(false),
                        damageRule.chargeFor(stored.scooterType())))
                .toList();
    }
}
