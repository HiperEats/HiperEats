package pt.ua.hipereats.domain.rules;

/**
 * The two rules of use the chain manager changes, the same for every store (HE-483): the reservation
 * validity (BR5, 15 min by default) and the low-battery alert level (BR8, 15 % by default). The limits are an
 * assumption of HE-483, not in the Product Specification.
 *
 * @param reservationValidityMinutes how long a reservation holds the scooter, from 1 to 60 minutes
 * @param lowBatteryAlertLevelPercent a battery at or below this level is low, from 1 to 99 %
 */
public record RulesOfUse(int reservationValidityMinutes, int lowBatteryAlertLevelPercent) {

    public static final int MIN_VALIDITY_MINUTES = 1;
    public static final int MAX_VALIDITY_MINUTES = 60;
    public static final int MIN_ALERT_LEVEL_PERCENT = 1;
    public static final int MAX_ALERT_LEVEL_PERCENT = 99;

    public RulesOfUse {
        if (reservationValidityMinutes < MIN_VALIDITY_MINUTES || reservationValidityMinutes > MAX_VALIDITY_MINUTES) {
            throw new IllegalArgumentException("The reservation validity must be from " + MIN_VALIDITY_MINUTES + " to "
                    + MAX_VALIDITY_MINUTES + " minutes: " + reservationValidityMinutes);
        }
        if (lowBatteryAlertLevelPercent < MIN_ALERT_LEVEL_PERCENT
                || lowBatteryAlertLevelPercent > MAX_ALERT_LEVEL_PERCENT) {
            throw new IllegalArgumentException("The low-battery alert level must be from " + MIN_ALERT_LEVEL_PERCENT
                    + " to " + MAX_ALERT_LEVEL_PERCENT + " %: " + lowBatteryAlertLevelPercent);
        }
    }
}
