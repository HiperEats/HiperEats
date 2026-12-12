package pt.ua.hipereats;

import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.ua.hipereats.domain.charge.DamageRule;

/** The contract values charged to the chain for damage (BR11, HE-203), read from configuration (Product Specification, 3.2). */
@Configuration
public class ChargeRulesConfiguration {

    /** BR11: the contract value of a scooter damaged by negligence, or missing, charged to the chain. */
    @Bean
    DamageRule damageRule(
            @Value("${hipereats.rules.damage.standard-value-eur}") BigDecimal standardValue,
            @Value("${hipereats.rules.damage.long-range-value-eur}") BigDecimal longRangeValue) {
        return new DamageRule(standardValue, longRangeValue);
    }
}
