package pt.ua.hipereats.domain.maintenance;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

/**
 * BR9: the SLA deadline of a maintenance ticket. One opened at peak is due after the peak deadline; one
 * opened off-peak, after the off-peak deadline or after the peak deadline counted from the start of the
 * next peak, whichever comes first. The values come from configuration (Product Specification, 3.2).
 *
 * @param peaks           the peaks of every day, in any order; at least one
 * @param peakDeadline    the time to resolve a ticket at peak
 * @param offPeakDeadline the time to resolve a ticket off-peak
 * @param zone            the time zone of the peaks
 */
public record SlaRule(List<PeakWindow> peaks, Duration peakDeadline, Duration offPeakDeadline, ZoneId zone) {

    /** When a ticket opened at this moment is due. */
    public Instant deadlineFor(Instant openedAt) {
        return openedAt; // HE-200: stub
    }
}
