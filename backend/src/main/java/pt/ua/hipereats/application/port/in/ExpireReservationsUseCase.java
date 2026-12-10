package pt.ua.hipereats.application.port.in;

/** Inbound port: the reservations not used within their validity expire (HE-33, BR5). */
public interface ExpireReservationsUseCase {

    /**
     * Expires every reservation whose validity is over, and releases its scooter.
     *
     * @return how many reservations expired
     */
    int expireReservations();
}
