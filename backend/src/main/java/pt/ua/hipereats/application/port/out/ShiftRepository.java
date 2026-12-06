package pt.ua.hipereats.application.port.out;

import java.time.Instant;
import java.util.List;
import pt.ua.hipereats.domain.shift.Shift;

/** Outbound port: the couriers' shifts, loaded as data (HE-214); used for BR3 by HE-32 and HE-33. */
public interface ShiftRepository {

    /**
     * The courier's shifts that start in [from, to), ordered by start. A shift that starts the day
     * before and crosses midnight is not among them: the shifts of the platform (11:00 to 15:00 and
     * 18:00 to 22:00) do not cross it. BR3 for a booking (HE-32, HE-33) needs the shift that covers a
     * moment, a query of its own.
     */
    List<Shift> findStartingBetween(long courierId, Instant from, Instant to);
}
