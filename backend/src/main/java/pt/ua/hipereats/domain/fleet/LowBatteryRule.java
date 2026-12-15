package pt.ua.hipereats.domain.fleet;

/**
 * BR8: a battery at or below the alert level is low. The level comes from configuration (Product
 * Specification, 3.2: 15 % by default; the chain manager can change it, see {@code StoredLowBatteryRule}).
 */
public class LowBatteryRule {

    private final int alertLevelPercent;

    /** @param alertLevelPercent the alert level, from 0 to 100 % */
    public LowBatteryRule(int alertLevelPercent) {
        if (alertLevelPercent < 0 || alertLevelPercent > 100) {
            throw new IllegalArgumentException(
                    "The low-battery alert level must be between 0 and 100 %: " + alertLevelPercent);
        }
        this.alertLevelPercent = alertLevelPercent;
    }

    /** The alert level, in %. */
    public int alertLevelPercent() {
        return alertLevelPercent;
    }

    /** True if a scooter with this battery level is at or below the alert level. */
    public boolean isLow(int batteryPercent) {
        return batteryPercent <= alertLevelPercent();
    }
}
