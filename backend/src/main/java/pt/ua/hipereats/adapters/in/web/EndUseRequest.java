package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The change of a booking the courier asks for (HE-34): only ending a use, with {@code "status": "ENDED"}.
 *
 * @param status the new status of the booking
 */
public record EndUseRequest(
        @Schema(
                description = "ENDED, the only change a courier can make",
                example = "ENDED",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String status) {

    /** Whether the request ends the use; anything else is invalid input. */
    boolean endsTheUse() {
        return "ENDED".equals(status);
    }
}
