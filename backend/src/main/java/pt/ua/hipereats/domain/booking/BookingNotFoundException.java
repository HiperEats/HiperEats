package pt.ua.hipereats.domain.booking;

public class BookingNotFoundException extends RuntimeException {

    public BookingNotFoundException(long id) {
        super("No booking " + id);
    }
}
