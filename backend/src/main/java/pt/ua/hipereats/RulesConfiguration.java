package pt.ua.hipereats;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.ua.hipereats.application.RulesOfUseService;
import pt.ua.hipereats.application.StoredLowBatteryRule;
import pt.ua.hipereats.application.StoredReservationRule;
import pt.ua.hipereats.application.port.out.RulesOfUseRepository;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.RangeRule;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;
import pt.ua.hipereats.domain.fleet.UnlockRetryRule;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The fixed business rule values, read from configuration (Product Specification, 3.2). */
@Configuration
public class RulesConfiguration {

    @Bean
    RangeRule rangeRule(
            @Value("${hipereats.rules.range.standard-full-km}") BigDecimal standardFullRangeKm,
            @Value("${hipereats.rules.range.long-range-full-km}") BigDecimal longRangeFullRangeKm,
            @Value("${hipereats.rules.range.margin}") BigDecimal margin) {
        return new RangeRule(standardFullRangeKm, longRangeFullRangeKm, margin);
    }

    @Bean
    ScooterTypeRule scooterTypeRule(
            @Value("${hipereats.rules.scooter-type.standard-max-km}") BigDecimal standardMaxDistanceKm) {
        return new ScooterTypeRule(standardMaxDistanceKm);
    }

    /**
     * The rules the chain manager changes (HE-483): the configured values are the defaults until the first
     * change.
     */
    @Bean
    RulesOfUseService rulesOfUseService(
            RulesOfUseRepository repository,
            Clock clock,
            @Value("${hipereats.rules.reservation.validity-minutes}") int defaultValidityMinutes,
            @Value("${hipereats.rules.low-battery.alert-level-percent}") int defaultAlertLevelPercent) {
        return new RulesOfUseService(
                repository, new RulesOfUse(defaultValidityMinutes, defaultAlertLevelPercent), clock);
    }

    @Bean
    LowBatteryRule lowBatteryRule(RulesOfUseService rules) {
        return new StoredLowBatteryRule(rules);
    }

    @Bean
    DeliveryRadiusRule deliveryRadiusRule(@Value("${hipereats.rules.delivery-radius-km}") BigDecimal radiusKm) {
        return new DeliveryRadiusRule(radiusKm);
    }

    @Bean
    ReservationRule reservationRule(RulesOfUseService rules) {
        return new StoredReservationRule(rules);
    }

    @Bean
    UnlockRetryRule unlockRetryRule(
            @Value("${hipereats.rules.unlock.ack-timeout-seconds}") long ackTimeoutSeconds,
            @Value("${hipereats.rules.unlock.max-attempts}") int maxAttempts) {
        return new UnlockRetryRule(Duration.ofSeconds(ackTimeoutSeconds), maxAttempts);
    }
}
