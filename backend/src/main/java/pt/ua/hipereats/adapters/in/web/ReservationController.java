package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.ua.hipereats.application.port.in.CancelReservationUseCase;
import pt.ua.hipereats.application.port.in.ReserveScooterUseCase;
import pt.ua.hipereats.domain.booking.Booking;

/** A courier reserves a scooter for a delivery (HE-33) and cancels a reservation (HE-38). */
@RestController
@RequestMapping("/api/v1/bookings/reservations")
@Tag(name = "Bookings", description = "The couriers' reservations of scooters")
public class ReservationController {

    private final ReserveScooterUseCase reserve;
    private final CancelReservationUseCase cancellation;

    public ReservationController(ReserveScooterUseCase reserve, CancelReservationUseCase cancellation) {
        this.reserve = reserve;
        this.cancellation = cancellation;
    }

    /**
     * The logged-in courier reserves a scooter of their store for a delivery; it stays reserved for
     * the validity of the reservation (BR5). 201 with the reservation, whose {@code Location} is the
     * booking's address; 400 invalid body; 403 not a courier; 404 unknown scooter; 409 the scooter is
     * not available; 422 a business rule refuses it, named in {@code rule} (BR1 to BR4, BR6, BR14).
     *
     * @param courier the logged-in courier, whose name is the email of the account
     */
    @PostMapping
    @PreAuthorize("hasRole('COURIER')")
    @Operation(
            summary = "Reserve a scooter of the courier's store for a delivery (courier)",
            description =
                    "HE-33: the courier reserves a scooter for a delivery order (HE-215), so that it waits for them at the"
                            + " store. The same rules as starting a use apply (BR1 to BR4, BR6, BR14). The scooter stays"
                            + " RESERVED for the validity of the reservation (BR5), and the reservation keeps its delivery:"
                            + " the courier then starts the use with POST /api/v1/bookings and only the scooter code. If it"
                            + " is not used in time, it expires and the scooter is available again.")
    @ApiResponse(responseCode = "201", description = "Reservation made; Location has its address")
    @ApiResponse(responseCode = "400", description = "Invalid body: no scooter code, or no valid orderId")
    @ApiResponse(responseCode = "403", description = "Not a courier")
    @ApiResponse(responseCode = "404", description = "No scooter with this code, or no delivery order with this id")
    @ApiResponse(
            responseCode = "409",
            description = "The scooter is not available, or another booking already holds the delivery order")
    @ApiResponse(
            responseCode = "422",
            description = "A rule refuses the reservation: outside the shift (BR3), another active booking (BR4), "
                    + "outside the radius (BR2), another store (BR6), type (BR14) or battery (BR1); or the order"
                    + " is for another store (HE-215)")
    public ResponseEntity<BookingResponse> reserve(@RequestBody ReservationRequest request, Authentication courier) {
        Booking reservation = reserve.reserve(courier.getName(), request.toCommand());
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/bookings/{id}")
                .buildAndExpand(reservation.id())
                .toUri();
        return ResponseEntity.created(location).body(BookingResponse.from(reservation));
    }

    /**
     * The logged-in courier cancels their reservation while it is valid (HE-38, BR5); its scooter is
     * available again at once. 200 with the cancelled reservation; 403 not a courier, or another
     * courier's reservation; 404 unknown booking; 409 the reservation expired or already became a use.
     *
     * @param id the booking id of the reservation
     * @param courier the logged-in courier, whose name is the email of the account
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('COURIER')")
    @Operation(
            summary = "Cancel the courier's reservation while it is valid (courier)",
            description = "HE-38: the courier no longer needs the reserved scooter and cancels the reservation"
                    + " while it is valid (BR5), so that its scooter is available again at once for other"
                    + " couriers. The booking is kept with its new status.")
    @ApiResponse(responseCode = "200", description = "Reservation cancelled; its scooter is available again")
    @ApiResponse(responseCode = "403", description = "Not a courier, or the reservation is another courier's")
    @ApiResponse(responseCode = "404", description = "No booking with this id")
    @ApiResponse(responseCode = "409", description = "The reservation expired (BR5) or already became a use")
    public BookingResponse cancel(
            @Parameter(description = "The booking id of the reservation, as in the Location of its creation")
                    @PathVariable
                    long id,
            Authentication courier) {
        return BookingResponse.from(cancellation.cancel(courier.getName(), id));
    }
}
