package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.BusinessKpiQuery;
import pt.ua.hipereats.application.port.in.StoreKpis;
import pt.ua.hipereats.application.port.out.StoreRepository;
import pt.ua.hipereats.application.port.out.UsageReportRepository;
import pt.ua.hipereats.domain.report.BusinessKpis;
import pt.ua.hipereats.domain.report.ReportPeriod;

/** Computes the business KPIs of each store (HE-484). Who may see them is decided by the web adapter. */
@Service
public class BusinessKpiService implements BusinessKpiQuery {

    private final StoreRepository stores;
    private final UsageReportRepository usage;
    private final Clock clock;

    public BusinessKpiService(StoreRepository stores, UsageReportRepository usage, Clock clock) {
        this.stores = stores;
        this.usage = usage;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StoreKpis> kpisOf(LocalDate from, LocalDate to) {
        ReportPeriod period = new ReportPeriod(from, to, clock.getZone());
        Instant now = clock.instant();
        return stores.listAll().stream()
                .map(store -> new StoreKpis(
                        store.id(),
                        store.name(),
                        BusinessKpis.of(
                                period,
                                now,
                                usage.fleetSize(store.id()),
                                usage.usesOfStore(store.id(), period.start(), period.end()),
                                usage.ticketsOfStore(store.id(), period.start(), period.end()))))
                .toList();
    }
}
