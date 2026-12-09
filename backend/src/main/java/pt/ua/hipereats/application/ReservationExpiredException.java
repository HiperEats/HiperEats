package pt.ua.hipereats.application;

/** The courier's own reservation of the scooter is no longer valid (BR5): its use cannot start (HE-32). */
public class ReservationExpiredException extends RuntimeException {

    public ReservationExpiredException(String scooterCode) {
        super("Your reservation of scooter " + scooterCode
                + " has expired; reserve it again or choose another scooter");
    }
}
