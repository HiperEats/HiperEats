package pt.ua.hipereats.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import pt.ua.hipereats.domain.report.TicketTimes;
import pt.ua.hipereats.domain.report.UseTime;

/**
 * Outbound port: what the business KPIs of the stores are computed from (HE-484). Each method reads every store at
 * once, by the id of the store; a store with nothing to read is not in the map.
 */
public interface UsageReportRepository {

    /**
     * The scooters of each store that count for its utilization in the span: those not retired, and the retired ones
     * with a use that overlaps the span. The platform does not record when a scooter was registered or retired, so a
     * scooter not retired counts for the whole span.
     */
    Map<Long, Integer> fleetSizeByStore(Instant from, Instant to);

    /** The uses of each store's scooters that overlap the span: started before {@code to}, ended after {@code from}. */
    Map<Long, List<UseTime>> usesByStore(Instant from, Instant to);

    /** The tickets of each store's scooters due, or closed, from {@code from} (included) to {@code to} (excluded). */
    Map<Long, List<TicketTimes>> ticketsByStore(Instant from, Instant to);
}
