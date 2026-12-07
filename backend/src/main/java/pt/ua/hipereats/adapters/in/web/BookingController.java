package pt.ua.hipereats.adapters.in.web;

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
import pt.ua.hipereats.domain.booking.BookingNotFoundException;
import pt.ua.hipereats.domain.booking.Booking;

/** The couriers' bookings of scooters (HE-32: start a use). */
@RestController
@RequestMapping("/api/v1/bookings")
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
    public BookingResponse booking(@PathVariable long id, Authentication courier) {
        return bookings.findForCourier(courier.getName(), id).map(BookingResponse::from)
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
    public ResponseEntity<BookingResponse> startUse(@RequestBody StartUseRequest request, Authentication courier) {
        Booking use = startUse.start(courier.getName(), request.toCommand());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(use.id()).toUri();
        return ResponseEntity.created(location).body(BookingResponse.from(use));
    }
}
