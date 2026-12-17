package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.hipereats.domain.booking.Booking;

/**
 * The change of a booking the courier asks for: either ending the use, with {@code "status": "ENDED"}
 * (HE-34), or reporting a problem with its scooter, with {@code "problem"} (HE-201); never both.
 *
 * @param status  the new status of the booking
 * @param problem the problem the courier reports with the scooter
 */
public record EndUseRequest(
        @Schema(
                description = "ENDED, to end the use (HE-34); left out when the courier reports a problem",
                example = "ENDED",
                allowableValues = "ENDED")
        String status,

        @Schema(
                description = "HE-201: the problem with the scooter, 1 to 500 characters, not blank; left"
                        + " out when the courier ends the use",
                example = "The brakes are loose",
                maxLength = Booking.MAX_PROBLEM_LENGTH)
        String problem) {

    /** Whether the request ends the use, and nothing else. */
    boolean endsTheUse() {
        return "ENDED".equals(status) && problem == null;
    }

    /** Whether the request reports a valid problem, and nothing else. */
    boolean reportsAProblem() {
        return status == null
                && problem != null
                && !problem.isBlank()
                && problem.strip().length() <= Booking.MAX_PROBLEM_LENGTH;
    }
}
