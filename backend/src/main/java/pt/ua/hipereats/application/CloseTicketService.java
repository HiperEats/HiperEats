package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.CloseTicketUseCase;
import pt.ua.hipereats.application.port.in.ClosedTicket;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.PaymentGateway;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.DamageRule;
import pt.ua.hipereats.domain.charge.PaymentFailedException;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicketNotFoundException;
import pt.ua.hipereats.domain.maintenance.TicketClosingForbiddenException;
import pt.ua.hipereats.domain.maintenance.TicketDamage;

/**
 * An operator closes a maintenance ticket, and so does a technician, while no technician is assigned to it or while
 * it is assigned to them (HE-203): the ticket is resolved and its
 * scooter goes from maintenance to available (BR11), unless it is missing: then it goes to inactive, so that no
 * courier books it, until an operator reactivates it, if it is found, or retires it (HE-205). A damage by negligence, or a missing scooter, is charged to
 * the chain at its contract value, once (HE-205). The closing is stored in a transaction; the charge is paid after it,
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
    private final TransactionOperations transaction;
    private final Clock clock;

    public CloseTicketService(
            MaintenanceTicketRepository tickets,
            ScooterRepository scooters,
            UserAccountRepository accounts,
            ChargeRepository charges,
            PaymentGateway payments,
            DamageRule damageRule,
            TransactionOperations transaction,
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
    public ClosedTicket close(long ticketId, String actorEmail, TicketDamage damage) {
        Closing closing = transaction.execute(status -> closeInTransaction(ticketId, actorEmail, damage));
        return new ClosedTicket(closing.ticket(), closing.pendingCharge().map(this::payDamage));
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
        if (!ticket.isClosableBy(actor)) {
            throw new TicketClosingForbiddenException(ticketId);
        }
        Instant now = clock.instant();
        MaintenanceTicket resolved = tickets.save(ticket.resolve(now, damage));
        Scooter scooter = scooters.findAndLock(ticket.scooterCode())
                .orElseThrow(() -> new ScooterNotFoundException(ticket.scooterCode()));
        scooters.update(afterClosing(scooter, damage), scooter.state());
        Optional<Charge> pending = damage == TicketDamage.NONE
                ? Optional.empty()
                : Optional.of(charges.save(Charge.damage(resolved.id(), damageRule.chargeFor(scooter.type()), now)));
        return new Closing(resolved, pending);
    }

    /**
     * The scooter goes where the closing says, from the state the operator left it in (BR11). An operator may have
     * deactivated it, or put it back in service, while its ticket was open (ReportFaultService), so a scooter that is
     * no longer in maintenance keeps its state. A missing scooter becomes inactive, unless it already is or is retired.
     */
    private static Scooter afterClosing(Scooter scooter, TicketDamage damage) {
        if (damage == TicketDamage.MISSING) {
            boolean alreadyOut = scooter.state() == ScooterState.INACTIVE || scooter.state() == ScooterState.RETIRED;
            return alreadyOut ? scooter : scooter.deactivate();
        }
        return scooter.state() == ScooterState.MAINTENANCE ? scooter.returnFromMaintenance() : scooter;
    }

    /**
     * BR11: a refusal or no answer from Stripe leaves the charge FAILED, and the ticket stays closed; the charge is
     * not retried in the MVP (as HE-204). Returns the charge as it is stored, PAID or FAILED.
     */
    private Charge payDamage(Charge pending) {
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
            return charges.save(pending.failed());
        }
        return charges.save(pending.paid(reference));
    }

    /** The closed ticket, and the damage charge to pay once the closing is stored, if there is one. */
    private record Closing(MaintenanceTicket ticket, Optional<Charge> pendingCharge) {}
}
