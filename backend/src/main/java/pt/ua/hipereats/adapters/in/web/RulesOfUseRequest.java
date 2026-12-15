package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.hipereats.application.InvalidRulesOfUseException;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The new rules of use (HE-483): both values, the same for every store. */
public record RulesOfUseRequest(
        @Schema(
                description = "BR5: how long a reservation holds the scooter, in minutes, from 1 to 60.",
                example = "10")
        Integer reservationValidityMinutes,

        @Schema(description = "BR8: a battery at or below this level is low, in percent, from 1 to 99.", example = "20")
        Integer lowBatteryAlertLevelPercent) {

    RulesOfUse toDomain() {
        if (reservationValidityMinutes == null || lowBatteryAlertLevelPercent == null) {
            throw new InvalidRulesOfUseException(
                    "Both reservationValidityMinutes and lowBatteryAlertLevelPercent are required.");
        }
        try {
            return new RulesOfUse(reservationValidityMinutes, lowBatteryAlertLevelPercent);
        } catch (IllegalArgumentException e) {
            throw new InvalidRulesOfUseException(e.getMessage());
        }
    }
}
