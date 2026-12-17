package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** A row of {@code rules_of_use}: one change of the rules of use of the chain (HE-483, BR5, BR8). */
@Entity
@Table(name = "rules_of_use")
class RulesOfUseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reservation_validity_minutes", nullable = false)
    private int reservationValidityMinutes;

    @Column(name = "low_battery_alert_level_percent", nullable = false)
    private int lowBatteryAlertLevelPercent;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected RulesOfUseEntity() {
        // for JPA
    }

    static RulesOfUseEntity from(RulesOfUse rules, Instant changedAt) {
        RulesOfUseEntity entity = new RulesOfUseEntity();
        entity.reservationValidityMinutes = rules.reservationValidityMinutes();
        entity.lowBatteryAlertLevelPercent = rules.lowBatteryAlertLevelPercent();
        entity.changedAt = changedAt;
        return entity;
    }

    RulesOfUse toDomain() {
        return new RulesOfUse(reservationValidityMinutes, lowBatteryAlertLevelPercent);
    }
}
