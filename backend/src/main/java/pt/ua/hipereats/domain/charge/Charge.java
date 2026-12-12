package pt.ua.hipereats.domain.charge;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * An amount billed to the hypermarket chain, never to a courier (BR7, HE-204). The overtime of an ended
 * use is charged through Stripe in test mode: a charge starts {@code PENDING}, then is {@code PAID} with
 * the Stripe reference, or {@code FAILED} when Stripe refuses it or does not answer. A failed charge is
 * not retried in the MVP.
 *
 * @param id              null until the charge is stored
 * @param bookingId       the use the overtime belongs to
 * @param type            what the charge is for
 * @param amount          the amount in euros, with 2 decimals; always positive (no charge for no overtime)
 * @param status          where the charge is in its payment
 * @param stripeReference the Stripe payment of a {@code PAID} charge; null otherwise
 * @param createdAt       when the use ended and the charge was created
 */
public record Charge(
        Long id,
        long bookingId,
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
    }

    /** The overtime of the use {@code bookingId}, to be paid by the chain (BR7). */
    public static Charge overtime(long bookingId, BigDecimal amount, Instant at) {
        return new Charge(null, bookingId, ChargeType.OVERTIME, amount, ChargeStatus.PENDING, null, at);
    }

    /**
     * Stripe accepted the payment of this pending charge.
     *
     * @throws IllegalStateException if the charge is not pending
     */
    public Charge paid(String reference) {
        requirePending();
        Objects.requireNonNull(reference, "reference");
        return new Charge(id, bookingId, type, amount, ChargeStatus.PAID, reference, createdAt);
    }

    /**
     * Stripe refused the payment of this pending charge, or did not answer.
     *
     * @throws IllegalStateException if the charge is not pending
     */
    public Charge failed() {
        requirePending();
        return new Charge(id, bookingId, type, amount, ChargeStatus.FAILED, null, createdAt);
    }

    /** The same charge with the id it was stored with. */
    public Charge withId(long newId) {
        return new Charge(newId, bookingId, type, amount, status, stripeReference, createdAt);
    }

    private void requirePending() {
        if (status != ChargeStatus.PENDING) {
            throw new IllegalStateException("Charge " + id + " is " + status + ", not pending");
        }
    }
}
