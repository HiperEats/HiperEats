package pt.ua.hipereats.application.port.in;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A use as the courier dashboard shows it (HE-39).
 *
 * @param id              the booking of the use
 * @param scooterCode     the scooter the courier used
 * @param storeName       the store of the scooter, where the use starts and ends (BR6)
 * @param startedAt       when the use started
 * @param endedAt         when the use ended; null while it is in progress
 * @param state           whether the courier is still using the scooter, or the use has ended
 * @param durationMinutes the whole minutes the use has lasted, counted up to now while it is in progress
 * @param distanceKm     the kilometres the use covered, to one decimal (BR10); null while it is in progress
 * @param overtimeCharge what the overtime of the use costs the chain, in euros (BR7), 0 when there is none;
 *                       null while it is in progress
 */
public record CourierUse(
        long id,
        String scooterCode,
        String storeName,
        Instant startedAt,
        Instant endedAt,
        State state,
        long durationMinutes,
        BigDecimal distanceKm,
        BigDecimal overtimeCharge) {

    /** IN_PROGRESS while the courier uses the scooter; ENDED once the use is ended (HE-34). */
    public enum State {
        IN_PROGRESS,
        ENDED
    }
}
