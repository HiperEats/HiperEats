package pt.ua.hipereats;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.ua.hipereats.domain.booking.OvertimeRule;
import pt.ua.hipereats.domain.fleet.ParkingAreaRule;

/** The fixed rule values of ending a use (HE-34), read from configuration (Product Specification, 3.2). */
@Configuration
public class EndUseRulesConfiguration {

    @Bean
    ParkingAreaRule parkingAreaRule(@Value("${hipereats.rules.parking-area.radius-m}") int radiusMeters) {
        return new ParkingAreaRule(radiusMeters);
    }

    @Bean
    OvertimeRule overtimeRule(
            @Value("${hipereats.rules.use.max-minutes}") long maxUseMinutes,
            @Value("${hipereats.rules.overtime.grace-minutes}") long graceMinutes,
            @Value("${hipereats.rules.overtime.period-minutes}") long periodMinutes,
            @Value("${hipereats.rules.overtime.fee-per-period-eur}") BigDecimal feePerPeriod) {
        return new OvertimeRule(
                Duration.ofMinutes(maxUseMinutes),
                Duration.ofMinutes(graceMinutes),
                Duration.ofMinutes(periodMinutes),
                feePerPeriod);
    }
}
