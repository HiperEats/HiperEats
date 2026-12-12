package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.regex.Pattern;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/**
 * Body of {@code POST /api/v1/maintenance-tickets}: the scooter to send to maintenance (HE-200). An
 * invalid body is refused with {@code 400 Bad Request}.
 *
 * @param reason the problem, as the operator writes it, without the spaces around it
 */
public record SendToMaintenanceRequest(
        @Schema(
                description = "The code of the scooter, which must be available",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String scooterCode,

        @Schema(
                description = "The problem noticed in the scooter: 1 to " + MaintenanceTicket.MAX_DESCRIPTION_LENGTH
                        + " characters, not counting the spaces around it",
                example = "Brake lever is loose",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String reason) {

    /** Anything but separators (Z) and control or format characters (C), such as the zero-width space. */
    private static final Pattern VISIBLE_CHARACTER = Pattern.compile("[^\\p{Z}\\p{C}]");

    public SendToMaintenanceRequest {
        if (scooterCode == null || scooterCode.isBlank()) {
            throw new IllegalArgumentException("scooterCode is required");
        }
        if (reason == null || !VISIBLE_CHARACTER.matcher(reason).find()) {
            throw new IllegalArgumentException("reason is required");
        }
        // PostgreSQL cannot store the character NUL in a text.
        if (reason.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("reason has a character that is not allowed");
        }
        reason = reason.strip();
        if (reason.length() > MaintenanceTicket.MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException(
                    "reason has at most " + MaintenanceTicket.MAX_DESCRIPTION_LENGTH + " characters");
        }
    }
}
