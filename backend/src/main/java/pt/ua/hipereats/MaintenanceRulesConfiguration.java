package pt.ua.hipereats;

import java.time.Duration;
import java.time.ZoneId;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.ua.hipereats.domain.maintenance.PeakWindow;
import pt.ua.hipereats.domain.maintenance.SlaRule;
import pt.ua.hipereats.domain.maintenance.SlaWarningRule;

/** The fixed rule values of maintenance (HE-200, HE-62), read from configuration (Product Specification, 3.2). */
@Configuration
public class MaintenanceRulesConfiguration {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    @Bean
    SlaRule slaRule(
            @Value("${hipereats.rules.sla.peaks}") String[] peaks,
            @Value("${hipereats.rules.sla.peak-hours}") long peakHours,
            @Value("${hipereats.rules.sla.off-peak-hours}") long offPeakHours) {
        return new SlaRule(
                Arrays.stream(peaks).map(PeakWindow::parse).toList(),
                Duration.ofHours(peakHours),
                Duration.ofHours(offPeakHours),
                LISBON);
    }

    @Bean
    SlaWarningRule slaWarningRule(@Value("${hipereats.rules.sla.warning-minutes}") long warningMinutes) {
        return new SlaWarningRule(Duration.ofMinutes(warningMinutes));
    }
}
