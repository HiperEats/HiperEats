package pt.ua.hipereats.domain.maintenance;

import java.time.Duration;
import java.time.Instant;

/**
 * BR16: a ticket is at risk when its SLA deadline is near, and breached once the deadline has passed.
 *
 * @param warning how long before the deadline the ticket is at risk; from configuration (Product
 *                Specification, 3.2)
 */
public record SlaWarningRule(Duration warning) {

    public SlaWarningRule {
        if (!warning.isPositive()) {
            throw new IllegalArgumentException("The warning before an SLA deadline must be positive: " + warning);
        }
    }

    /** At the deadline itself the ticket is still at risk, not breached. */
    public SlaStatus statusAt(Instant now, Instant dueAt) {
        if (now.isAfter(dueAt)) {
            return SlaStatus.BREACHED;
        }
        return now.isBefore(dueAt.minus(warning)) ? SlaStatus.ON_TIME : SlaStatus.AT_RISK;
    }
}
