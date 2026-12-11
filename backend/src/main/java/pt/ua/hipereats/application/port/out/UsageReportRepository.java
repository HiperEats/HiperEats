package pt.ua.hipereats.application.port.out;

import java.time.Instant;
import java.util.List;
import pt.ua.hipereats.domain.report.TicketTimes;
import pt.ua.hipereats.domain.report.UseTime;

/** Outbound port: what the business KPIs of a store are computed from (HE-484). */
public interface UsageReportRepository {

    /** The scooters of the store that count for its utilization: all of them but the retired ones. */
    int fleetSize(long storeId);

    /** The uses of the store's scooters that overlap the span: started before {@code to}, not ended before {@code from}. */
    List<UseTime> usesOfStore(long storeId, Instant from, Instant to);

    /** The tickets of the store's scooters due, or closed, from {@code from} (included) to {@code to} (excluded). */
    List<TicketTimes> ticketsOfStore(long storeId, Instant from, Instant to);
}
