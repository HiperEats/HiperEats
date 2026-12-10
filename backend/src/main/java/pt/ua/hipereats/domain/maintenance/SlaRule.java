package pt.ua.hipereats.domain.maintenance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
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

    public SlaRule {
        if (peaks.isEmpty()) {
            throw new IllegalArgumentException("The SLA needs at least one peak");
        }
        peaks = peaks.stream().sorted(Comparator.comparing(PeakWindow::start)).toList();
    }

    /** When a ticket opened at this moment is due. */
    public Instant deadlineFor(Instant openedAt) {
        ZonedDateTime opened = openedAt.atZone(zone);
        if (peaks.stream().anyMatch(peak -> peak.contains(opened.toLocalTime()))) {
            return openedAt.plus(peakDeadline);
        }
        Instant offPeakDue = openedAt.plus(offPeakDeadline);
        Instant nextPeakDue = nextPeakStart(opened).plus(peakDeadline);
        return nextPeakDue.isBefore(offPeakDue) ? nextPeakDue : offPeakDue;
    }

    /** The start of the first peak after this moment: today's, or tomorrow's first. */
    private Instant nextPeakStart(ZonedDateTime moment) {
        LocalDate today = moment.toLocalDate();
        return peaks.stream()
                .map(peak -> today.atTime(peak.start()).atZone(zone))
                .filter(start -> start.isAfter(moment))
                .findFirst()
                .orElseGet(
                        () -> today.plusDays(1).atTime(peaks.getFirst().start()).atZone(zone))
                .toInstant();
    }
}
