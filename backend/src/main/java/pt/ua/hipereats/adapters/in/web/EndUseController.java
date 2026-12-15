package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import pt.ua.hipereats.application.port.in.ActiveBookingQuery;
import pt.ua.hipereats.application.port.in.EndUseUseCase;
import pt.ua.hipereats.application.port.in.ReportProblemUseCase;
import pt.ua.hipereats.domain.booking.Booking;

/** The courier's use in progress: find it, report a problem with its scooter (HE-201) and end it (HE-34). */
@RestController
@RequestMapping("/api/v1/bookings")
@Tag(name = "Bookings", description = "The couriers' bookings of scooters")
public class EndUseController {

    private final EndUseUseCase endUse;
    private final ActiveBookingQuery activeBookings;
    private final ReportProblemUseCase reportProblem;

    public EndUseController(
            EndUseUseCase endUse, ActiveBookingQuery activeBookings, ReportProblemUseCase reportProblem) {
        this.endUse = endUse;
        this.activeBookings = activeBookings;
        this.reportProblem = reportProblem;
    }

    /**
     * The logged-in courier's active booking, a reservation or a use: a list with at most one (BR4),
     * empty when there is none. Only {@code active=true} is supported.
     */
    @GetMapping(params = "active=true")
    @PreAuthorize("hasRole('COURIER')")
    @Operation(
            summary = "The logged-in courier's active booking, a reservation or a use (courier)",
            description = "HE-34: the courier's active booking, so that the My use page shows the use in progress"
                    + " and lets the courier end it. A list with at most one booking, because a courier has at"
                    + " most one active booking (BR4); empty when there is none. HE-199: lowBattery is true once"
                    + " the battery of the use has reached the low-battery alert level (BR8, 15 % by default);"
                    + " it is raised once per use and stays on. My use reads this list again every 30 s.")
    @ApiResponse(responseCode = "200", description = "A list with the active booking, or empty")
    @ApiResponse(responseCode = "403", description = "Not a courier")
    public List<BookingResponse> active(
            @Parameter(
                            description = "Must be true: this filter is what selects the active booking",
                            schema = @Schema(type = "boolean", allowableValues = "true"))
                    @RequestParam
                    boolean active,
            Authentication courier) {
        return activeBookings.findActive(courier.getName()).map(BookingResponse::from).stream()
                .toList();
    }

    /**
     * The logged-in courier changes their use, an update of the booking: ends it with {@code "status":
     * "ENDED"} (HE-34), or reports a problem with its scooter with {@code "problem"} (HE-201), never both.
     * Ending answers 200 with the ended use and its overtime charge; 404 no use in progress with this
     * id; 422 the scooter is not locked within the parking area of its own store, named in {@code rule}
     * (BR6, BR12). Reporting answers 200 with the use and its problem; 404 no booking with this id; 409
     * the booking is not a use in progress. Both: 400 any other body; 403 not a courier, or another
     * courier's use.
     */
    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('COURIER')")
    @Operation(
            summary = "End the courier's use at the store of the scooter, or report a problem with it (courier)",
            description = "HE-34: the courier ends the use by setting the booking to ENDED. The scooter must be"
                    + " locked within the parking area of its own store, from a reading taken after the use"
                    + " started (BR6, BR12). The overtime beyond the maximum use or the end of the shift, past"
                    + " the grace period, is charged to the chain (BR7). A scooter with a problem reported by"
                    + " the courier, a fault or low battery goes to maintenance with one ticket (BR8); otherwise"
                    + " it is available again. HE-201: with \"problem\" instead of a status, the courier reports"
                    + " a problem with the scooter during the use; the use goes on, and the scooter goes to"
                    + " maintenance with a ticket for the problem when the use ends (BR8). Nothing is charged"
                    + " to the courier for it (BR11). The answer is then the use, with its problem.")
    @ApiResponse(
            responseCode = "200",
            description = "Use ended, with the overtime charged to the chain (BR7); or, for a report, the use with"
                    + " its problem (HE-201)",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(oneOf = {EndedUseResponse.class, BookingResponse.class})))
    @ApiResponse(
            responseCode = "400",
            description = "Invalid body: either status ENDED, or a problem of 1 to 500 characters, not both")
    @ApiResponse(responseCode = "403", description = "Not a courier, or the use is another courier's")
    @ApiResponse(responseCode = "404", description = "The courier has no use in progress, or no booking, with this id")
    @ApiResponse(
            responseCode = "409",
            description = "The booking is not a use in progress, for a report (HE-201); or another change of the"
                    + " same scooter is in progress; try again")
    @ApiResponse(
            responseCode = "422",
            description = "The scooter is not locked within the parking area of its own store, named in rule"
                    + " (BR6, BR12)")
    public Object change(
            @Parameter(description = "The id of the use, as listed by GET /api/v1/bookings?active=true") @PathVariable
                    long id,
            @RequestBody EndUseRequest request,
            Authentication courier) {
        if (request != null && request.endsTheUse()) {
            return EndedUseResponse.from(endUse.end(courier.getName(), id));
        }
        if (request != null && request.reportsAProblem()) {
            return BookingResponse.from(reportProblem.report(courier.getName(), id, request.problem()));
        }
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "A booking changes with \"status\": \"ENDED\", or with a \"problem\" of 1 to "
                        + Booking.MAX_PROBLEM_LENGTH + " characters, not both");
    }
}
