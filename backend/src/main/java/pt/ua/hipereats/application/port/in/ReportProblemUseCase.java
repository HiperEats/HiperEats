package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.booking.Booking;

/** Inbound port: a courier reports a problem with the scooter of their use in progress (HE-201). */
public interface ReportProblemUseCase {

    /**
     * Keeps the problem on the courier's use; the scooter stays in use, and goes to maintenance with a
     * ticket for the problem when the use ends (BR8). Nothing is charged for it (BR11).
     *
     * @return the use, with the problem
     * @throws pt.ua.hipereats.application.NoActiveUseException if the courier has no booking with this id
     * @throws pt.ua.hipereats.application.BookingOfAnotherCourierException if the booking is another courier's
     * @throws pt.ua.hipereats.application.UseNotInProgressException if the booking is not a use in progress
     * @throws IllegalArgumentException if the problem is blank or too long
     */
    Booking report(String courierEmail, long bookingId, String problem);
}
