package pt.ua.hipereats;

import java.time.Duration;
import java.time.ZoneId;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.ua.hipereats.domain.maintenance.PeakWindow;
import pt.ua.hipereats.domain.maintenance.SlaRule;

/** The fixed rule values of maintenance (HE-200), read from configuration (Product Specification, 3.2). */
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
}
