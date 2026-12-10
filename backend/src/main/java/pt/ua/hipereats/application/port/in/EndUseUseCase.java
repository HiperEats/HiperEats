package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.booking.Booking;

/** Inbound port: a courier ends their use of a scooter at its store (HE-34). */
public interface EndUseUseCase {

    /**
     * Ends the courier's use: the scooter is available again, or in maintenance with an open ticket
     * after low battery or a fault (BR8); overtime is charged to the chain (BR7).
     *
     * @return the ended use, with its overtime charge
     * @throws pt.ua.hipereats.application.NoActiveUseException if the courier has no use with this id in progress
     * @throws pt.ua.hipereats.application.BookingOfAnotherCourierException if the use is another courier's
     * @throws pt.ua.hipereats.domain.booking.BookingRefusedException (BR6, BR12) if the scooter is not locked
     *         within the parking area of its own store
     */
    Booking end(String courierEmail, long bookingId);
}
