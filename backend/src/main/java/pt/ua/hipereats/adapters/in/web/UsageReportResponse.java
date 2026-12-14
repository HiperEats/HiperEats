package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import pt.ua.hipereats.application.port.in.StoreKpis;

/** The business KPIs of one store in a period (HE-484), as the API returns them. */
record UsageReportResponse(
        long storeId,
        String storeName,
        LocalDate from,
        LocalDate to,
        long uses,
        BigDecimal usesPerDay,
        BigDecimal utilizationPercent,
        BigDecimal slaCompliancePercent,
        long averageTimeToRepairMinutes) {

    static UsageReportResponse from(StoreKpis store, LocalDate from, LocalDate to) {
        return new UsageReportResponse(
                store.storeId(),
                store.storeName(),
                from,
                to,
                store.kpis().uses(),
                store.kpis().usesPerDay(),
                store.kpis().utilizationPercent(),
                store.kpis().slaCompliancePercent(),
                store.kpis().averageTimeToRepairMinutes());
    }
}
