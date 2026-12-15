package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.StoreKpis;
import pt.ua.hipereats.application.port.out.StoreRepository;
import pt.ua.hipereats.application.port.out.UsageReportRepository;
import pt.ua.hipereats.domain.fleet.StoreSummary;
import pt.ua.hipereats.domain.report.UseTime;

/** The business KPIs of each store (HE-484): the data of every store is read once and given to its store. */
class BusinessKpiServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    // 2 and 3 November 2026 in Lisbon (UTC+0 then)
    private static final Instant FROM = Instant.parse("2026-11-02T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-11-04T00:00:00Z");

    private final StoreRepository stores = mock(StoreRepository.class);
    private final UsageReportRepository usage = mock(UsageReportRepository.class);
    private final BusinessKpiService service =
            new BusinessKpiService(stores, usage, Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), LISBON));

    @Test
    @Requirement("HE-484")
    void whenOnlyOneStoreHasData_thenEachStoreGetsItsOwnKpisAndTheOtherHasZero() {
        given(stores.listAll()).willReturn(List.of(new StoreSummary(1, "Aveiro"), new StoreSummary(2, "Ílhavo")));
        given(usage.fleetSizeByStore(FROM, TO)).willReturn(Map.of(1L, 2));
        given(usage.usesByStore(FROM, TO))
                .willReturn(Map.of(
                        1L,
                        List.of(new UseTime(
                                Instant.parse("2026-11-02T10:00:00Z"), Instant.parse("2026-11-02T13:00:00Z")))));
        given(usage.ticketsByStore(FROM, TO)).willReturn(Map.of());

        List<StoreKpis> kpis = service.kpisOf(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 3));

        assertThat(kpis).extracting(StoreKpis::storeName).containsExactly("Aveiro", "Ílhavo");
        assertThat(kpis.get(0).kpis().uses()).isEqualTo(1);
        assertThat(kpis.get(0).kpis().utilizationPercent()).isEqualByComparingTo("3.13");
        assertThat(kpis.get(1).kpis().uses()).isZero();
        assertThat(kpis.get(1).kpis().utilizationPercent()).isEqualByComparingTo("0");
    }
}
