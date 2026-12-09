package pt.ua.hipereats.application;

import java.time.Clock;
import java.util.Optional;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.ActiveBookingQuery;
import pt.ua.hipereats.application.port.in.EndUseUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterFaultRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.application.port.out.StoreLocationRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.OvertimeRule;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.ParkingAreaRule;

/** A courier ends their use of a scooter at its store (HE-34). */
public class EndUseService implements EndUseUseCase, ActiveBookingQuery {

    @SuppressWarnings({"java:S107", "unused"}) // one port or rule per dependency
    public EndUseService(
            UserAccountRepository accounts,
            BookingRepository bookings,
            ScooterRepository scooters,
            ShiftRepository shifts,
            StoreLocationRepository stores,
            TelemetryRepository telemetry,
            ScooterFaultRepository faults,
            MaintenanceTicketRepository tickets,
            ParkingAreaRule parkingArea,
            OvertimeRule overtimeRule,
            LowBatteryRule lowBattery,
            Clock clock,
            TransactionOperations transaction) {
        // HE-34
    }

    @Override
    public Booking end(String courierEmail, long bookingId) {
        throw new UnsupportedOperationException("HE-34");
    }

    @Override
    public Optional<Booking> findActive(String courierEmail) {
        throw new UnsupportedOperationException("HE-34");
    }
}
