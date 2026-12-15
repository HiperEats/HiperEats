package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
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
        // Both values are read as exact decimal numbers, so that a fractional one is refused here instead of
        // cut to a whole one by Jackson (60.9 minutes would become 60) or rounded by a double
        // (60.000000000000001 is 60.0). Like in every endpoint, a string of digits ("10") is still read as the
        // number.
        BigDecimal reservationValidityMinutes,

        @Schema(
                description = "BR8: a battery at or below this level is low, in percent, from 1 to 99: a whole number.",
                type = "integer",
                format = "int32",
                example = "20")
        BigDecimal lowBatteryAlertLevelPercent) {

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

    /** The value as a whole number; a fractional one, or one beyond an int, is refused instead of cut. */
    private static int wholeNumber(String name, BigDecimal value) {
        try {
            return value.intValueExact();
        } catch (ArithmeticException e) {
            throw new InvalidRulesOfUseException(name + " is a whole number.");
        }
    }
}
