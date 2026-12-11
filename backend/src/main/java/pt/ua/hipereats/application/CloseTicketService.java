package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.ua.hipereats.application.port.in.CloseTicketUseCase;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.PaymentGateway;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.DamageRule;
import pt.ua.hipereats.domain.charge.PaymentFailedException;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicketNotFoundException;
import pt.ua.hipereats.domain.maintenance.TicketClosingForbiddenException;
import pt.ua.hipereats.domain.maintenance.TicketDamage;

/**
 * An operator closes a maintenance ticket, and so does a technician, while no technician is assigned to it or while
 * it is assigned to them (HE-203): the ticket is resolved and its
 * scooter goes from maintenance to available (BR11). A damage by negligence, or a missing scooter, is charged to
 * the chain at its contract value, once. The closing is stored in a transaction; the charge is paid after it,
 * outside the transaction, as the overtime charges are (HE-204), so that a slow payment does not hold the scooter.
 */
@Service
public class CloseTicketService implements CloseTicketUseCase {

    private static final Logger log = LoggerFactory.getLogger(CloseTicketService.class);

    private final MaintenanceTicketRepository tickets;
    private final ScooterRepository scooters;
    private final UserAccountRepository accounts;
    private final ChargeRepository charges;
    private final PaymentGateway payments;
    private final DamageRule damageRule;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public CloseTicketService(
            MaintenanceTicketRepository tickets,
            ScooterRepository scooters,
            UserAccountRepository accounts,
            ChargeRepository charges,
            PaymentGateway payments,
            DamageRule damageRule,
            TransactionTemplate transaction,
            Clock clock) {
        this.tickets = tickets;
        this.scooters = scooters;
        this.accounts = accounts;
        this.charges = charges;
        this.payments = payments;
        this.damageRule = damageRule;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public MaintenanceTicket close(long ticketId, String actorEmail, TicketDamage damage) {
        Closing closing = transaction.execute(status -> closeInTransaction(ticketId, actorEmail, damage));
        closing.pendingCharge().ifPresent(this::payDamage);
        return closing.ticket();
    }

    /**
     * The scooter stays locked until the transaction ends, so that another change of its state cannot start from
     * the state this one read.
     */
    private Closing closeInTransaction(long ticketId, String actorEmail, TicketDamage damage) {
        MaintenanceTicket ticket =
                tickets.findAndLock(ticketId).orElseThrow(() -> new MaintenanceTicketNotFoundException(ticketId));
        UserAccount actor = accounts.findByEmail(UserAccount.normalizeEmail(actorEmail))
                .orElseThrow(() -> new TicketClosingForbiddenException(ticketId));
        if (!mayClose(actor, ticket)) {
            throw new TicketClosingForbiddenException(ticketId);
        }
        Instant now = clock.instant();
        MaintenanceTicket resolved = tickets.save(ticket.resolve(now, damage));
        Scooter scooter = scooters.findAndLock(ticket.scooterCode())
                .orElseThrow(() -> new ScooterNotFoundException(ticket.scooterCode()));
        scooters.update(scooter.returnFromMaintenance(), scooter.state());
        Optional<Charge> pending = damage == TicketDamage.NONE
                ? Optional.empty()
                : Optional.of(charges.save(Charge.damage(resolved.id(), damageRule.chargeFor(scooter.type()), now)));
        return new Closing(resolved, pending);
    }

    /**
     * BR11: a refusal or no answer from Stripe leaves the charge FAILED, and the ticket stays closed; the charge is
     * not retried in the MVP (as HE-204).
     */
    private void payDamage(Charge pending) {
        String reference;
        try {
            reference = payments.charge(pending);
        } catch (PaymentFailedException refusedOrSilent) {
            // The reason has the Stripe error code, never the key; it is what the chain's staff follow up on.
            log.warn(
                    "Damage charge {} of ticket {} was not paid: {}",
                    pending.id(),
                    pending.maintenanceTicketId(),
                    refusedOrSilent.getMessage());
            charges.save(pending.failed());
            return;
        }
        charges.save(pending.paid(reference));
    }

    /**
     * HE-203: an operator may close any ticket. A technician may close a ticket that no technician is assigned to, or
     * one assigned to them; a ticket assigned to another technician is theirs to close only if they are that one.
     */
    private static boolean mayClose(UserAccount actor, MaintenanceTicket ticket) {
        if (!actor.active()) {
            return false;
        }
        return actor.role() == Role.OPERATOR
                || (actor.role() == Role.TECHNICIAN
                        && (ticket.technicianId() == null
                                || (actor.id() != null && actor.id().equals(ticket.technicianId()))));
    }

    /** The closed ticket, and the damage charge to pay once the closing is stored, if there is one. */
    private record Closing(MaintenanceTicket ticket, Optional<Charge> pendingCharge) {}
}
