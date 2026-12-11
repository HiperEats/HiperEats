package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.BusinessKpiQuery;

/** The reports of the hypermarket chain: the business KPIs of each store (HE-484). */
@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports", description = "The usage reports of the hypermarket chain")
public class ReportController {

    private final BusinessKpiQuery kpis;

    public ReportController(BusinessKpiQuery kpis) {
        this.kpis = kpis;
    }

    @GetMapping("/usage")
    @PreAuthorize("hasAnyRole('CHAIN_MANAGER', 'ADMIN')")
    @Operation(
            summary = "The business KPIs of each store in a period (chain manager, admin)",
            description = "HE-484: uses and uses per day, utilization of the fleet, SLA compliance of the"
                    + " maintenance tickets (BR9) and average time to repair, computed from the stored uses and"
                    + " tickets. The period runs from the day from to the day to, both included, in"
                    + " Europe/Lisbon. A period that has not ended counts only until now: the uses per day divide by"
                    + " its days begun so far. A period with no data has every KPI at zero, but slaCompliancePercent, which is"
                    + " null when no ticket due in the period has a known result.")
    @ApiResponse(responseCode = "200", description = "The KPIs of every store, ordered by the store's name")
    @ApiResponse(
            responseCode = "400",
            description = "A date is missing, is not a date, is not in the years 1 to 9999, or to is before from")
    @ApiResponse(responseCode = "403", description = "Not a chain manager or an admin")
    public List<UsageReportResponse> usage(
            @Parameter(description = "First day of the period, ISO-8601 (2026-11-01)")
                    @RequestParam
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate from,
            @Parameter(description = "Last day of the period, included, ISO-8601 (2026-11-30)")
                    @RequestParam
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate to) {
        return kpis.kpisOf(from, to).stream()
                .map(store -> UsageReportResponse.from(store, from, to))
                .toList();
    }
}
