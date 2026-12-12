package pt.ua.hipereats.domain.metrics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.OptionalDouble;

/**
 * The current value of a technology-facing metric against its SLO (HE-485).
 *
 * @param slo   the SLO the metric is checked against
 * @param value the value in the unit of the page ({@link MetricKind#unit()}), rounded to
 *              {@link #DECIMALS} decimals as the page shows it, or {@code null} when there is none:
 *              no requests in the window
 */
public record MetricReading(PlatformSlo slo, Double value) {

    public static final int DECIMALS = 2;

    /** From the value Prometheus measured (seconds, or a fraction for the errors). */
    public static MetricReading of(PlatformSlo slo, OptionalDouble measured) {
        if (measured.isEmpty()) {
            return new MetricReading(slo, null);
        }
        double shown = BigDecimal.valueOf(slo.kind().fromMeasured(measured.getAsDouble()))
                .setScale(DECIMALS, RoundingMode.HALF_UP)
                .doubleValue();
        return new MetricReading(slo, shown);
    }

    /**
     * Highlighted on the page. The value is compared as the page shows it, so a value shown at the limit
     * meets the SLO, as in the alerts of HE-478 (for example, "95 % of the requests within 500 ms"); with
     * no value there is nothing to highlight.
     */
    public boolean aboveSlo() {
        return value != null && value > slo.limit();
    }
}
