package pt.ua.hipereats.domain.charge;

/** Where a charge is in its payment: {@code PENDING} until Stripe answers, then {@code PAID} or {@code FAILED}. */
public enum ChargeStatus {
    PENDING,
    PAID,
    FAILED
}
