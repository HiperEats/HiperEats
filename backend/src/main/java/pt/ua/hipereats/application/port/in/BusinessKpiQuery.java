package pt.ua.hipereats.application.port.in;

import java.time.LocalDate;
import java.util.List;

/** The chain manager and the admin follow the business KPIs of each store (HE-484). */
public interface BusinessKpiQuery {

    /**
     * The KPIs of every store from the day {@code from} to the day {@code to}, both included, in Europe/Lisbon;
     * the stores ordered by name.
     *
     * @throws pt.ua.hipereats.domain.report.InvalidReportPeriodException if {@code to} is before {@code from}
     */
    List<StoreKpis> kpisOf(LocalDate from, LocalDate to);
}
