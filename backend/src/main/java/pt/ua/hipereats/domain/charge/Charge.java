package pt.ua.hipereats.domain.charge;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * An amount billed to the hypermarket chain, never to a courier. The overtime of an ended use (BR7, HE-204)
 * and a scooter damaged or missing (BR11, HE-203) are charged through Stripe in test mode: a charge starts
 * {@code PENDING}, then is {@code PAID} with the Stripe reference, or {@code FAILED} when Stripe refuses it or
 * does not answer. A failed charge is not retried in the MVP.
 *
 * @param id                   null until the charge is stored
 * @param bookingId            the use the overtime belongs to; null for a damage charge
 * @param maintenanceTicketId  the ticket of the damaged or missing scooter; null for an overtime charge
 * @param type                 what the charge is for; its link is the use or the ticket that matches it
 * @param amount               the amount in euros, with 2 decimals; always positive (no charge for no overtime)
 * @param status               where the charge is in its payment
 * @param stripeReference      the Stripe payment of a {@code PAID} charge; null otherwise
 * @param createdAt            when the use ended, or the ticket was closed, and the charge was created
 */
public record Charge(
        Long id,
        Long bookingId,
        Long maintenanceTicketId,
        ChargeType type,
        BigDecimal amount,
        ChargeStatus status,
        String stripeReference,
        Instant createdAt) {

    public Charge {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("A charge must be positive: " + amount);
        }
        if ((type == ChargeType.OVERTIME) != (bookingId != null)
                || (type == ChargeType.DAMAGE) != (maintenanceTicketId != null)) {
            throw new IllegalArgumentException("An overtime charge names its use, a damage charge its ticket: " + type);
        }
    }

    /** An overtime charge of the use {@code bookingId}, as the charges were before the damage charges (HE-204). */
    public Charge(
            Long id,
            long bookingId,
            ChargeType type,
            BigDecimal amount,
            ChargeStatus status,
            String stripeReference,
            Instant createdAt) {
        this(id, bookingId, null, type, amount, status, stripeReference, createdAt);
    }

    /** The overtime of the use {@code bookingId}, to be paid by the chain (BR7). */
    public static Charge overtime(long bookingId, BigDecimal amount, Instant at) {
        return new Charge(null, bookingId, null, ChargeType.OVERTIME, amount, ChargeStatus.PENDING, null, at);
    }

    /** The damage to the scooter of this ticket, to be paid by the chain at its contract value (BR11, HE-203). */
    public static Charge damage(long maintenanceTicketId, BigDecimal amount, Instant at) {
        return new Charge(null, null, maintenanceTicketId, ChargeType.DAMAGE, amount, ChargeStatus.PENDING, null, at);
    }

    /**
     * Stripe accepted the payment of this pending charge.
     *
     * @throws IllegalStateException if the charge is not pending
     */
    public Charge paid(String reference) {
        requirePending();
        Objects.requireNonNull(reference, "reference");
        return new Charge(id, bookingId, maintenanceTicketId, type, amount, ChargeStatus.PAID, reference, createdAt);
    }

    /**
     * Stripe refused the payment of this pending charge, or did not answer.
     *
     * @throws IllegalStateException if the charge is not pending
     */
    public Charge failed() {
        requirePending();
        return new Charge(id, bookingId, maintenanceTicketId, type, amount, ChargeStatus.FAILED, null, createdAt);
    }

    /** The same charge with the id it was stored with. */
    public Charge withId(long newId) {
        return new Charge(newId, bookingId, maintenanceTicketId, type, amount, status, stripeReference, createdAt);
    }

    private void requirePending() {
        if (status != ChargeStatus.PENDING) {
            throw new IllegalStateException("Charge " + id + " is " + status + ", not pending");
        }
    }
}
