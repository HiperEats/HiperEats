package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The rules of use in effect (HE-483). */
public record RulesOfUseResponse(
        @Schema(description = "BR5: how long a reservation holds the scooter, in minutes (15 by default).")
        int reservationValidityMinutes,

        @Schema(description = "BR8: a battery at or below this level is low, in percent (15 by default).")
        int lowBatteryAlertLevelPercent) {

    static RulesOfUseResponse from(RulesOfUse rules) {
        return new RulesOfUseResponse(rules.reservationValidityMinutes(), rules.lowBatteryAlertLevelPercent());
    }
}
