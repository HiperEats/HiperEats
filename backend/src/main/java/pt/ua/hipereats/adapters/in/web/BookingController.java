package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.ua.hipereats.application.port.in.CourierBookingQuery;
import pt.ua.hipereats.application.port.in.StartUseUseCase;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingNotFoundException;

/** The couriers' bookings of scooters (HE-32: start a use). */
@RestController
@RequestMapping("/api/v1/bookings")
@Tag(name = "Bookings", description = "The couriers' bookings of scooters")
public class BookingController {

    private final StartUseUseCase startUse;
    private final CourierBookingQuery bookings;

    public BookingController(StartUseUseCase startUse, CourierBookingQuery bookings) {
        this.startUse = startUse;
        this.bookings = bookings;
    }

    /**
     * One of the logged-in courier's own bookings (the {@code Location} of a new use). 404 if it does
     * not exist or is another courier's, so that its existence is not revealed; 403 not a courier.
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('COURIER')")
    @Operation(
            summary = "One of the logged-in courier's own bookings",
            description =
                    "HE-32: the booking that the Location of a new use points to, a reservation or a use, with its delivery, shift and times. HE-199: lowBattery is true once the battery of the use has reached the low-battery alert level (BR8, 15 % by default); it is raised once per use and stays on. Only the courier's own bookings: another courier's answers 404, so that its existence is not revealed.")
    @ApiResponse(responseCode = "200", description = "The booking")
    @ApiResponse(responseCode = "403", description = "Not a courier")
    @ApiResponse(responseCode = "404", description = "No booking with this id, or it is another courier's")
    public BookingResponse booking(
            @Parameter(description = "The id of the booking, as in the Location of POST /api/v1/bookings") @PathVariable
                    long id,
            Authentication courier) {
        return bookings.findForCourier(courier.getName(), id)
                .map(BookingResponse::from)
                .orElseThrow(() -> new BookingNotFoundException(id));
    }

    /**
     * The logged-in courier starts a use of a scooter of their store, right away or of the scooter
     * they reserved (then without a delivery: the reservation keeps its own); the platform unlocks it
     * (BR12). 201 with the use; 400 invalid body, or a delivery sent for a reserved scooter; 403 not a
     * courier; 404 unknown scooter; 409 the scooter is not available (or reserved by someone else), or
     * the courier's own reservation of it has expired;
     * 422 a business rule refuses it, named in {@code rule} (BR1 to BR6, BR14).
     *
     * @param courier the logged-in courier, whose name is the email of the account
     */
    @PostMapping
    @PreAuthorize("hasRole('COURIER')")
    @Operation(
            summary = "Start a use of a scooter of the courier's store; the platform unlocks it (courier)",
            description =
                    "HE-32 and HE-33: the courier starts a use for a delivery order (HE-215), right away (with orderId) or of the scooter they reserved (only the scooter code: the reservation keeps its order). The distance checked is the order's, computed by the platform. The scooter must be of the courier's store, available, of a type that serves the distance and with the range for the delivery, and the courier must be on shift with no other active booking (BR1 to BR4, BR6, BR14). The platform then sends the unlock command to the scooter (BR12).")
    @ApiResponse(responseCode = "201", description = "Use started; Location has its address")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid body: no scooter code, no orderId for a scooter not reserved, or an orderId sent"
                    + " for a reserved scooter")
    @ApiResponse(responseCode = "403", description = "Not a courier")
    @ApiResponse(responseCode = "404", description = "No scooter with this code, or no delivery order with this id")
    @ApiResponse(
            responseCode = "409",
            description = "The scooter is not available, the courier's own reservation of it has expired, or"
                    + " another booking already holds the delivery order")
    @ApiResponse(
            responseCode = "422",
            description = "A business rule refuses the use, named in rule (BR1 to BR4, BR6, BR14), or the order is"
                    + " for another store (HE-215)")
    public ResponseEntity<BookingResponse> startUse(@RequestBody StartUseRequest request, Authentication courier) {
        Booking use = startUse.start(courier.getName(), request.toCommand());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(use.id())
                .toUri();
        return ResponseEntity.created(location).body(BookingResponse.from(use));
    }
}
