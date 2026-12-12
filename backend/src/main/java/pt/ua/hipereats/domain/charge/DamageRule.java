package pt.ua.hipereats.domain.charge;

import java.math.BigDecimal;
import java.util.Objects;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** The contract value of a scooter damaged by negligence or missing, charged to the chain (BR11, HE-203). */
public record DamageRule(BigDecimal standardValue, BigDecimal longRangeValue) {

    public DamageRule {
        Objects.requireNonNull(standardValue, "standardValue");
        Objects.requireNonNull(longRangeValue, "longRangeValue");
    }

    /** The amount billed for a scooter of this type: 600 euros for a standard one, 900 for a long-range one. */
    public BigDecimal chargeFor(ScooterType type) {
        return switch (type) {
            case STANDARD -> standardValue;
            case LONG_RANGE -> longRangeValue;
        };
    }
}
