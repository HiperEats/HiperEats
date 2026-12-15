package pt.ua.hipereats.application;

import pt.ua.hipereats.domain.fleet.LowBatteryRule;

/** BR8 with the alert level the chain manager set (HE-483): the level in effect when the battery is checked. */
public class StoredLowBatteryRule extends LowBatteryRule {

    private final RulesOfUseService rules;

    public StoredLowBatteryRule(RulesOfUseService rules) {
        super(1);
        this.rules = rules;
    }

    @Override
    public int alertLevelPercent() {
        return rules.get().lowBatteryAlertLevelPercent();
    }
}
