package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.booking.Booking;

/** Inbound port: a courier reserves a scooter for a delivery (HE-33). */
public interface ReserveScooterUseCase {

    /**
     * Reserves the scooter for the delivery; it stays reserved for the validity of the reservation (BR5).
     *
     * @param courierEmail the logged-in courier
     * @return the reservation, stored
     * @throws pt.ua.hipereats.domain.fleet.ScooterNotFoundException            unknown scooter
     * @throws pt.ua.hipereats.domain.booking.BookingRefusedException           a business rule refuses it
     * @throws pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException not available
     */
    Booking reserve(String courierEmail, ReserveScooterCommand command);
}
