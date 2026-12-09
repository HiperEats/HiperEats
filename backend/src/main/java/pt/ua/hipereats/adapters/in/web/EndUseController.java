package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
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

/** The courier's use in progress: find it and end it (HE-34). */
@RestController
@RequestMapping("/api/v1/bookings")
@Tag(name = "Bookings", description = "The couriers' bookings of scooters")
public class EndUseController {

    private final EndUseUseCase endUse;
    private final ActiveBookingQuery activeBookings;

    public EndUseController(EndUseUseCase endUse, ActiveBookingQuery activeBookings) {
        this.endUse = endUse;
        this.activeBookings = activeBookings;
    }

    /**
     * The logged-in courier's active booking, a reservation or a use: a list with at most one (BR4),
     * empty when there is none. Only {@code active=true} is supported.
     */
    @GetMapping(params = "active=true")
    @PreAuthorize("hasRole('COURIER')")
    @Operation(summary = "The logged-in courier's active booking, a reservation or a use (courier)")
    @ApiResponse(responseCode = "200", description = "A list with the active booking, or empty")
    @ApiResponse(responseCode = "403", description = "Not a courier")
    public List<BookingResponse> active(@RequestParam boolean active, Authentication courier) {
        return activeBookings.findActive(courier.getName()).map(BookingResponse::from).stream()
                .toList();
    }

    /**
     * The logged-in courier ends their use: an update of the booking to {@code ENDED}. 200 with the
     * ended use and its overtime charge; 400 any other change; 403 not a courier, or another courier's
     * use; 404 no use in progress with this id; 422 the scooter is not locked within the parking area
     * of its own store, named in {@code rule} (BR6, BR12).
     */
    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('COURIER')")
    @Operation(summary = "End the courier's use at the store of the scooter (courier)")
    @ApiResponse(responseCode = "200", description = "Use ended, with the overtime charged to the chain (BR7)")
    @ApiResponse(responseCode = "400", description = "Invalid body: the only change is status ENDED")
    @ApiResponse(responseCode = "403", description = "Not a courier, or the use is another courier's")
    @ApiResponse(responseCode = "404", description = "The courier has no use in progress with this id")
    @ApiResponse(responseCode = "409", description = "Another change of the same scooter is in progress; try again")
    @ApiResponse(
            responseCode = "422",
            description = "The scooter is not locked within the parking area of its own store, named in rule"
                    + " (BR6, BR12)")
    public EndedUseResponse end(@PathVariable long id, @RequestBody EndUseRequest request, Authentication courier) {
        if (request == null || !request.endsTheUse()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "The only change of a booking is \"status\": \"ENDED\"");
        }
        return EndedUseResponse.from(endUse.end(courier.getName(), id));
    }
}
