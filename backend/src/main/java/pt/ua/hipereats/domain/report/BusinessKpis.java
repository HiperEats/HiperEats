package pt.ua.hipereats.domain.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * The business KPIs of one store in one period (HE-484), computed from its uses and its maintenance tickets.
 * A period with no data has every KPI at zero, but the SLA compliance, which is not known. The specification
 * names the KPIs but not how they are computed; these are the definitions of the team (HE-484):
 *
 * <ul>
 *   <li><b>uses</b>: the uses that started in the period; <b>uses per day</b> divides them by its days that
 *       have begun, today included, so that a period that has not ended is not diluted by the days to come.
 *   <li><b>utilization</b>: the time the scooters were in use, inside the period and until now, over the time
 *       of the fleet in that same span (number of scooters times its length). The fleet is the store's
 *       scooters that are not retired, and the retired ones that were in use in the period: the platform does
 *       not record when a scooter was registered or retired.
 *   <li><b>SLA compliance</b>, the availability against the SLA: of the tickets due in the period whose result
 *       is known (closed, or still open past their deadline), the share closed by their deadline (BR9). With no
 *       such ticket it is not known (null), not zero: a store with no tickets has not failed the SLA.
 *   <li><b>average time to repair</b>: from opened to closed, of the tickets closed in the period, in minutes.
 * </ul>
 *
 * @param usesPerDay                 two decimals
 * @param utilizationPercent         0 to 100, two decimals
 * @param slaCompliancePercent       0 to 100, two decimals; null when no ticket due in the period has a known result
 * @param averageTimeToRepairMinutes rounded to the nearest minute
 */
public record BusinessKpis(
        long uses,
        BigDecimal usesPerDay,
        BigDecimal utilizationPercent,
        BigDecimal slaCompliancePercent,
        long averageTimeToRepairMinutes) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /**
     * @param now       the time of the platform: the part of the period after it has not happened yet
     * @param fleetSize the scooters of the store that count for the utilization in the period
     * @param uses      the uses of the store's scooters that may overlap the period
     * @param tickets   the tickets of the store's scooters that may be due or closed in the period
     */
    public static BusinessKpis of(
            ReportPeriod period, Instant now, int fleetSize, List<UseTime> uses, List<TicketTimes> tickets) {
        long started =
                uses.stream().filter(use -> period.contains(use.startedAt())).count();
        return new BusinessKpis(
                started,
                ratio(BigDecimal.valueOf(started), BigDecimal.valueOf(period.daysBegunBy(now))),
                utilization(period, now, fleetSize, uses),
                slaCompliance(period, now, tickets),
                averageTimeToRepair(period, tickets));
    }

    private static BigDecimal utilization(ReportPeriod period, Instant now, int fleetSize, List<UseTime> uses) {
        Instant start = period.start();
        Instant end = earlier(period.end(), now);
        if (!end.isAfter(start)) {
            return percent(0, 0);
        }
        long inUse = uses.stream()
                .mapToLong(
                        use -> overlapSeconds(use.startedAt(), use.endedAt() == null ? now : use.endedAt(), start, end))
                .sum();
        return percent(inUse, fleetSize * Duration.between(start, end).toSeconds());
    }

    private static BigDecimal slaCompliance(ReportPeriod period, Instant now, List<TicketTimes> tickets) {
        List<TicketTimes> known = tickets.stream()
                .filter(ticket -> period.contains(ticket.dueAt()))
                .filter(ticket -> ticket.resolvedAt() != null || ticket.dueAt().isBefore(now))
                .toList();
        long met = known.stream()
                .filter(ticket ->
                        ticket.resolvedAt() != null && !ticket.resolvedAt().isAfter(ticket.dueAt()))
                .count();
        return known.isEmpty() ? null : percent(met, known.size());
    }

    private static long averageTimeToRepair(ReportPeriod period, List<TicketTimes> tickets) {
        List<Long> seconds = tickets.stream()
                .filter(ticket -> ticket.resolvedAt() != null && period.contains(ticket.resolvedAt()))
                .map(ticket ->
                        Duration.between(ticket.openedAt(), ticket.resolvedAt()).toSeconds())
                .toList();
        if (seconds.isEmpty()) {
            return 0;
        }
        long total = seconds.stream().mapToLong(Long::longValue).sum();
        return BigDecimal.valueOf(total)
                .divide(BigDecimal.valueOf(seconds.size() * 60L), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    private static long overlapSeconds(Instant from, Instant to, Instant start, Instant end) {
        Instant overlapStart = from.isAfter(start) ? from : start;
        Instant overlapEnd = earlier(to, end);
        return overlapEnd.isAfter(overlapStart)
                ? Duration.between(overlapStart, overlapEnd).toSeconds()
                : 0;
    }

    private static Instant earlier(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static BigDecimal percent(long part, long whole) {
        return ratio(BigDecimal.valueOf(part).multiply(HUNDRED), BigDecimal.valueOf(whole));
    }

    /** {@code part / whole} with two decimals; zero when {@code whole} is zero (no data). */
    private static BigDecimal ratio(BigDecimal part, BigDecimal whole) {
        if (whole.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return part.divide(whole, 2, RoundingMode.HALF_UP);
    }
}
