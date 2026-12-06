package pt.ua.hipereats.acceptance;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import java.time.LocalTime;
import pt.ua.hipereats.TestClock;

/**
 * The time of day of a scenario (BR3 and the other rules about time). The features write it as
 * "19:40"; the platform clock is fixed at that time of today in Europe/Lisbon, and back to the real
 * time after the scenario.
 */
public class ClockSteps {

    private final TestClock clock;

    public ClockSteps(TestClock clock) {
        this.clock = clock;
    }

    /** A time of day as the features write it: "18:00" or, to the second, "19:15:01". */
    @ParameterType("\\d{2}:\\d{2}(?::\\d{2})?")
    public LocalTime time(String time) {
        return LocalTime.parse(time);
    }

    @Given("the time is {time}")
    public void theTimeIs(LocalTime time) {
        clock.setTimeOfToday(time);
    }

    @After
    public void backToTheRealTime() {
        clock.reset();
    }
}
