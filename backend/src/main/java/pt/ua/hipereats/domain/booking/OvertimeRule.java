package pt.ua.hipereats.domain.booking;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/**
 * BR7: overtime is the time a use lasts beyond the maximum use duration or beyond the end of the
 * courier's shift, whichever comes first. After a grace period it is charged per started period to the
 * hypermarket chain, never to the courier. The values come from configuration (Product Specification,
 * 3.2: maximum use 4 h, grace 15 min, then 2 EUR per started 15 min).
 *
 * @param maxUse       the longest a use may last
 * @param grace        overtime up to this is not charged
 * @param period       overtime after the grace is charged per started period
 * @param feePerPeriod the fee of each started period, in euros
 */
public record OvertimeRule(Duration maxUse, Duration grace, Duration period, BigDecimal feePerPeriod) {

    /** The overtime of a use that started at {@code startedAt}, in a shift that ends at {@code shiftEndsAt}. */
    public Duration overtime(Instant startedAt, Instant shiftEndsAt, Instant endedAt) {
        throw new UnsupportedOperationException("HE-34");
    }

    /** What the chain is charged for this overtime, in euros with 2 decimals. */
    public BigDecimal charge(Duration overtime) {
        throw new UnsupportedOperationException("HE-34");
    }
}
