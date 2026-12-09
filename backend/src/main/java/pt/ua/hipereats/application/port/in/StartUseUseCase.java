package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.booking.Booking;

/** Inbound port: a courier starts a use of a scooter (HE-32). */
public interface StartUseUseCase {

    /**
     * Starts the use and sends the unlock command to the scooter (BR12).
     *
     * @param courierEmail the logged-in courier
     * @return the use, stored
     * @throws pt.ua.hipereats.domain.fleet.ScooterNotFoundException            unknown scooter
     * @throws pt.ua.hipereats.domain.booking.BookingRefusedException           a business rule refuses it
     * @throws pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException not available, and not
     *                                                                          reserved by this courier
     * @throws pt.ua.hipereats.application.DeliveryRequiredException            no delivery and no reservation
     */
    Booking start(String courierEmail, StartUseCommand command);
}
