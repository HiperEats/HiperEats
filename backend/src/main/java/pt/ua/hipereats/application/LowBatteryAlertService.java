package pt.ua.hipereats.application;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.LowBatteryAlertUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;

/**
 * The courier is alerted when the battery of the use reaches the alert level (HE-199, BR8). The alert is
 * kept on the booking of the use, once: the courier sees it in the active use ({@code GET
 * /api/v1/bookings/{id}}), and the readings after it change nothing.
 *
 * <p>Most readings are above the level or of a scooter already alerted: they are answered without a
 * lock. Only the first low reading of a use locks the scooter, as the end of a use does (HE-34), and
 * reads the booking again, so that it never stores over a use that ended meanwhile.
 */
@Service
public class LowBatteryAlertService implements LowBatteryAlertUseCase {

    private static final Logger log = LoggerFactory.getLogger(LowBatteryAlertService.class);

    private final ScooterRepository scooters;
    private final BookingRepository bookings;
    private final LowBatteryRule lowBattery;

    public LowBatteryAlertService(ScooterRepository scooters, BookingRepository bookings, LowBatteryRule lowBattery) {
        this.scooters = scooters;
        this.bookings = bookings;
        this.lowBattery = lowBattery;
    }

    @Override
    @Transactional
    public void alert(String scooterCode, int batteryPercent, Instant readAt) {
        if (!lowBattery.isLow(batteryPercent)) {
            return;
        }
        bookings.findInUseByScooter(scooterCode)
                .filter(use -> isToBeAlerted(use, readAt))
                .ifPresent(use -> alertUnderLock(use, readAt));
    }

    /** A reading taken before the use started is not of this use, and a use is alerted once. */
    private static boolean isToBeAlerted(Booking use, Instant readAt) {
        return !readAt.isBefore(use.startedAt()) && !use.hasLowBatteryAlert();
    }

    private void alertUnderLock(Booking use, Instant readAt) {
        scooters.findAndLock(use.scooterCode());
        bookings.findByIdAgain(use.id())
                .filter(current -> current.status() == BookingStatus.IN_USE)
                .filter(current -> isToBeAlerted(current, readAt))
                .ifPresent(current -> {
                    bookings.save(current.alertLowBattery(readAt));
                    log.info("Use {} of scooter {}: low battery, courier alerted", current.id(), current.scooterCode());
                });
    }
}
