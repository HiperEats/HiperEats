package pt.ua.hipereats.domain.report;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * The period of a report (HE-484): from the day {@code from} to the day {@code to}, both included, in the
 * time zone of the platform. It starts at midnight of {@code from} and ends at midnight after {@code to}.
 */
public record ReportPeriod(LocalDate from, LocalDate to, ZoneId zone) {

    public ReportPeriod {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(zone, "zone");
        if (to.isBefore(from)) {
            throw new InvalidReportPeriodException("The period ends (" + to + ") before it starts (" + from + ")");
        }
    }

    /** Midnight at the start of {@code from}, included. */
    public Instant start() {
        return from.atStartOfDay(zone).toInstant();
    }

    /** Midnight after {@code to}, excluded. */
    public Instant end() {
        return to.plusDays(1).atStartOfDay(zone).toInstant();
    }

    /** How many days the period has, at least 1. */
    public long days() {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }

    /** Whether this moment is in the period: from its start, included, to its end, excluded. */
    public boolean contains(Instant moment) {
        return !moment.isBefore(start()) && moment.isBefore(end());
    }
}
