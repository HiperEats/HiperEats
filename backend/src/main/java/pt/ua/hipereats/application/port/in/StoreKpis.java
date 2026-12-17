package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.report.BusinessKpis;

/** The business KPIs of one store in a period (HE-484). */
public record StoreKpis(long storeId, String storeName, BusinessKpis kpis) {}
