package pt.ua.hipereats.domain.booking;

/** A business rule refuses the booking; {@link #rule()} names it ({@code BR1}, {@code BR3}, ...). */
public class BookingRefusedException extends RuntimeException {

    private final String rule;

    public BookingRefusedException(String rule, String message) {
        super(message);
        this.rule = rule;
    }

    public String rule() {
        return rule;
    }
}
