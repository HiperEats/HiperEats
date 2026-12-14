package pt.ua.hipereats;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * The platform clock of the tests that start the whole application: the real time, until a scenario
 * sets the time of day ("Given the time is 18:00", BR3); then fixed at that time of today in
 * Europe/Lisbon. {@code ClockSteps} puts the real time back after every scenario.
 *
 * <p>Only the platform's own uses of time follow it: the time of a deactivation, the expiry shown
 * after a log-in, the check of telemetry dated in the future. Keycloak keeps the real time for the
 * tokens it issues, so a scenario that sets an earlier time and then deactivates an account would
 * see the old token accepted: set the time only where a rule about time is tested.
 */
public class TestClock extends Clock {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    /** The fixed moment, or null for the real time. */
    private volatile Instant fixed;

    /** Fixes the clock at this time of today, in Europe/Lisbon. */
    public void setTimeOfToday(LocalTime time) {
        fixed = today().atTime(time).atZone(LISBON).toInstant();
    }

    /** Back to the real time. */
    /** The next day at this time of day in Europe/Lisbon, for a scenario that goes past midnight (HE-198). */
    public void setTimeOfTomorrow(LocalTime time) {
        fixed = today().plusDays(1).atTime(time).atZone(LISBON).toInstant();
    }

    /** Moves the clock on by {@code duration} from its current moment, and fixes it there (HE-196). */
    public void advance(Duration duration) {
        fixed = instant().plus(duration);
    }

    public void reset() {
        fixed = null;
    }

    /** The day of the clock in Europe/Lisbon. */
    public LocalDate today() {
        return LocalDate.ofInstant(instant(), LISBON);
    }

    @Override
    public ZoneId getZone() {
        return LISBON;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        Instant moment = fixed;
        return moment == null ? Clock.system(zone) : Clock.fixed(moment, zone);
    }

    @Override
    public Instant instant() {
        Instant moment = fixed;
        return moment == null ? Instant.now() : moment;
    }
}
