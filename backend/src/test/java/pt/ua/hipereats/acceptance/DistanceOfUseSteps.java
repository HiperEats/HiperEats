package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/** The distance each use covers, from the scooter's positions (HE-198, BR10). */
public class DistanceOfUseSteps {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    private final SeeAvailableScootersSteps fleet;
    private final TestClock clock;
    private final RecordTelemetryUseCase telemetry;
    private final JdbcClient jdbc;
    private int readings;

    public DistanceOfUseSteps(
            SeeAvailableScootersSteps fleet, TestClock clock, RecordTelemetryUseCase telemetry, JdbcClient jdbc) {
        this.fleet = fleet;
        this.clock = clock;
        this.telemetry = telemetry;
        this.jdbc = jdbc;
    }

    /** A position reported by the scooter, one second after the previous report of the scenario. */
    @Given("scooter {string} reports that it is at {double}, {double}")
    public void reportsThatItIsAt(String code, double latitude, double longitude) {
        readings++;
        telemetry.record(new TelemetryReading(
                fleet.code(code),
                clock.instant().plusSeconds(readings).atOffset(ZoneOffset.UTC),
                60,
                latitude,
                longitude,
                true,
                null));
    }

    /** The use of the scooter started at this time of today, not at the time the active-use step gives. */
    @Given("the use of scooter {string} started at {time}")
    public void theUseStartedAt(String code, LocalTime time) {
        Instant startedAt = clock.today().atTime(time).atZone(LISBON).toInstant();
        jdbc.sql("UPDATE bookings SET started_at = :started WHERE scooter_code = :code AND status = 'IN_USE'")
                .param("started", Timestamp.from(startedAt))
                .param("code", fleet.code(code))
                .update();
    }

    @Given("the use of scooter {string} has ended")
    public void theUseHasEnded(String code) {
        jdbc.sql("UPDATE bookings SET status = 'ENDED', ended_at = :ended, overtime_charge = 0"
                        + " WHERE scooter_code = :code AND status = 'IN_USE'")
                .param("ended", Timestamp.from(clock.instant()))
                .param("code", fleet.code(code))
                .update();
    }

    @Given("the time is {time} the next day")
    public void theTimeIsTheNextDay(LocalTime time) {
        clock.setTimeOfTomorrow(time);
    }

    @Then("the use of scooter {string} covers {bigdecimal} km")
    public void theUseCovers(String code, BigDecimal kilometres) {
        BigDecimal covered = jdbc.sql("SELECT COALESCE(SUM(d.distance_km), 0) FROM use_distances d"
                        + " JOIN bookings b ON b.id = d.booking_id WHERE b.scooter_code = :code")
                .param("code", fleet.code(code))
                .query(BigDecimal.class)
                .single();
        assertThat(covered).isEqualByComparingTo(kilometres);
    }
}
