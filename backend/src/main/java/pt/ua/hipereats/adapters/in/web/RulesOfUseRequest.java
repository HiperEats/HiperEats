package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.hipereats.application.InvalidRulesOfUseException;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The new rules of use (HE-483): both values, the same for every store. */
public record RulesOfUseRequest(
        @Schema(
                description =
                        "BR5: how long a reservation holds the scooter, in minutes, from 1 to 60: a whole number.",
                type = "integer",
                format = "int32",
                example = "10")
        // Both values are read as numbers of any kind, so that a decimal one is refused here instead of cut
        // to a whole one by Jackson (60.9 minutes would become 60). Like in every endpoint, a string of
        // digits ("10") is still read as the number.
        Double reservationValidityMinutes,

        @Schema(
                description = "BR8: a battery at or below this level is low, in percent, from 1 to 99: a whole number.",
                type = "integer",
                format = "int32",
                example = "20")
        Double lowBatteryAlertLevelPercent) {

    RulesOfUse toDomain() {
        if (reservationValidityMinutes == null || lowBatteryAlertLevelPercent == null) {
            throw new InvalidRulesOfUseException(
                    "Both reservationValidityMinutes and lowBatteryAlertLevelPercent are required.");
        }
        try {
            return new RulesOfUse(
                    wholeNumber("reservationValidityMinutes", reservationValidityMinutes),
                    wholeNumber("lowBatteryAlertLevelPercent", lowBatteryAlertLevelPercent));
        } catch (IllegalArgumentException e) {
            throw new InvalidRulesOfUseException(e.getMessage());
        }
    }

    /** The value as a whole number; a decimal one, or one beyond an int, is refused instead of cut. */
    private static int wholeNumber(String name, double value) {
        if (value % 1 != 0 || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new InvalidRulesOfUseException(name + " is a whole number.");
        }
        return (int) value;
    }
}
