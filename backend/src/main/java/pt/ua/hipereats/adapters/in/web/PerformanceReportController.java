package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.TechnologyMetrics;
import pt.ua.hipereats.application.port.in.TechnologyMetricsQuery;
import pt.ua.hipereats.domain.metrics.MetricReading;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/** The technology-facing metrics of the platform against their SLOs (HE-485), at {@code /api/v1/reports/performance}. */
@RestController
@RequestMapping("/api/v1/reports/performance")
@Tag(name = "Reports", description = "Usage reports, business KPIs and the technology metrics of the platform")
public class PerformanceReportController {

    /** The row of each SLO on the page: the flow it measures; the page groups the rows by kind. */
    private static final Map<PlatformSlo, String> NAMES = new EnumMap<>(Map.ofEntries(
            Map.entry(PlatformSlo.START_USE, "Start a use"),
            Map.entry(PlatformSlo.RESERVE, "Reserve a scooter"),
            Map.entry(PlatformSlo.END_USE, "End a use"),
            Map.entry(PlatformSlo.LOG_IN, "Log in"),
            Map.entry(PlatformSlo.AVAILABLE_SCOOTERS, "See available scooters"),
            Map.entry(PlatformSlo.MY_SHIFT, "See my shift"),
            Map.entry(PlatformSlo.OPERATOR_DASHBOARD, "Operator dashboard"),
            Map.entry(PlatformSlo.REPORTS, "Reports"),
            Map.entry(PlatformSlo.START_USE_ERRORS, "Start a use"),
            Map.entry(PlatformSlo.RESERVE_ERRORS, "Reserve a scooter"),
            Map.entry(PlatformSlo.END_USE_ERRORS, "End a use"),
            Map.entry(PlatformSlo.LOG_IN_ERRORS, "Log in"),
            Map.entry(PlatformSlo.AVAILABLE_SCOOTERS_ERRORS, "See available scooters"),
            Map.entry(PlatformSlo.MY_SHIFT_ERRORS, "See my shift"),
            Map.entry(PlatformSlo.API_SERVER_ERRORS, "Whole API"),
            Map.entry(PlatformSlo.TELEMETRY_LAG, "Scooter telemetry")));

    private final TechnologyMetricsQuery metrics;

    public PerformanceReportController(TechnologyMetricsQuery metrics) {
        this.metrics = metrics;
    }

    /** The name of the row of this SLO on the page. */
    public static String nameOf(PlatformSlo slo) {
        return NAMES.get(slo);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('CHAIN_MANAGER', 'ADMIN')")
    @Operation(
            summary = "See API latency, error rate and telemetry lag against their SLOs (chain manager and admin)",
            description =
                    "HE-485: the p95 latency and the share of server errors of each critical flow, the share of server errors of the whole API and the p95 telemetry lag over the last 5 minutes, read from the platform metrics in Prometheus (HE-478), each with the limit of its SLO (docs/slos.md) and whether it is above it, so that the chain manager knows the platform meets its SLOs.")
    @ApiResponse(responseCode = "200", description = "The metrics, one per SLO")
    @ApiResponse(responseCode = "403", description = "Not a chain manager or an admin")
    @ApiResponse(
            responseCode = "503",
            description = "The platform metrics cannot be read: Prometheus is down or not deployed")
    public PerformanceReportResponse performance() {
        return PerformanceReportResponse.of(metrics.technologyMetrics());
    }

    @Schema(description = "The technology-facing metrics of the platform (HE-485)")
    public record PerformanceReportResponse(
            @Schema(description = "When the metrics were read")
            OffsetDateTime measuredAt,

            @Schema(description = "How many minutes back each value looks", example = "5")
            int windowMinutes,

            @Schema(description = "One metric per SLO") List<MetricResponse> metrics) {

        static PerformanceReportResponse of(TechnologyMetrics metrics) {
            return new PerformanceReportResponse(
                    metrics.measuredAt(),
                    metrics.windowMinutes(),
                    metrics.readings().stream().map(MetricResponse::of).toList());
        }
    }

    @Schema(description = "A metric against its SLO")
    public record MetricResponse(
            @Schema(
                    description = "Which metric",
                    allowableValues = {
                        "START_USE",
                        "RESERVE",
                        "END_USE",
                        "LOG_IN",
                        "AVAILABLE_SCOOTERS",
                        "MY_SHIFT",
                        "OPERATOR_DASHBOARD",
                        "REPORTS",
                        "START_USE_ERRORS",
                        "RESERVE_ERRORS",
                        "END_USE_ERRORS",
                        "LOG_IN_ERRORS",
                        "AVAILABLE_SCOOTERS_ERRORS",
                        "MY_SHIFT_ERRORS",
                        "API_SERVER_ERRORS",
                        "TELEMETRY_LAG"
                    })
            String id,

            @Schema(description = "Its name on the page", example = "Start a use")
            String name,

            @Schema(
                    description =
                            "What it measures: the p95 latency of a flow, the share of server errors (5xx) of the API, or the p95 telemetry lag",
                    allowableValues = {"LATENCY", "SERVER_ERRORS", "TELEMETRY_LAG"})
            String kind,

            @Schema(description = "The SLO it is checked against", example = "SLO1")
            String slo,

            @Schema(
                    description =
                            "Its current value in its unit, rounded to 2 decimals; null when there were no requests in the window",
                    nullable = true)
            Double value,

            @Schema(
                    description = "The unit of the value and of the limit",
                    allowableValues = {"ms", "%", "s"})
            String unit,

            @Schema(description = "The highest value that meets the SLO, in the same unit", example = "500")
            double limit,

            @Schema(description = "Whether the value is above the limit: highlighted on the page")
            boolean aboveSlo) {

        static MetricResponse of(MetricReading reading) {
            return new MetricResponse(
                    reading.slo().name(),
                    nameOf(reading.slo()),
                    reading.slo().kind().name(),
                    reading.slo().sloId(),
                    reading.value(),
                    reading.slo().kind().unit(),
                    reading.slo().limit(),
                    reading.aboveSlo());
        }
    }
}
