package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Steps of {@code HE-197_fault_from_telemetry.feature}. The scooter is the one of {@link
 * ScenarioScooterSteps}; it reports through the telemetry use case, as the simulator would. The
 * tickets are read from the database, because no endpoint lists them yet (HE-62).
 */
public class FaultFromTelemetrySteps {

    private final ScenarioScooterSteps scooter;
    private final RecordTelemetryUseCase telemetry;
    private final TestClock clock;
    private final JdbcClient jdbc;

    /** Each reading is a second newer than the one before, so that none is ignored as stale. */
    private int readings;

    public FaultFromTelemetrySteps(
            ScenarioScooterSteps scooter, RecordTelemetryUseCase telemetry, TestClock clock, DataSource dataSource) {
        this.scooter = scooter;
        this.telemetry = telemetry;
        this.clock = clock;
        this.jdbc = JdbcClient.create(dataSource);
    }

    private void report(String fault) {
        readings++;
        telemetry.record(new TelemetryReading(
                scooter.code(),
                clock.instant().plusSeconds(readings).atOffset(ZoneOffset.UTC),
                80,
                40.6405,
                -8.6538,
                true,
                fault));
    }

    private List<Map<String, Object>> tickets() {
        return jdbc.sql("SELECT reason, fault_code, status FROM maintenance_tickets WHERE scooter_code = :code")
                .param("code", scooter.code())
                .query()
                .listOfRows();
    }

    @When("the scooter reports the fault {string}")
    public void theScooterReportsTheFault(String fault) {
        report(fault);
    }

    @When("the scooter reports no fault")
    public void theScooterReportsNoFault() {
        report(null);
    }

    @Then("the scooter has one open ticket for the fault {string}")
    public void theScooterHasOneOpenTicketForTheFault(String fault) {
        assertThat(tickets()).containsExactly(Map.of("reason", "FAULT", "fault_code", fault, "status", "OPEN"));
    }

    @Then("the scooter has no ticket")
    public void theScooterHasNoTicket() {
        assertThat(tickets()).isEmpty();
    }

    @Then("the ticket of the fault is due at {time} the same day")
    public void theTicketOfTheFaultIsDueAt(LocalTime time) {
        assertThat(jdbc.sql("SELECT due_at FROM maintenance_tickets WHERE scooter_code = :code")
                        .param("code", scooter.code())
                        .query((row, number) -> row.getTimestamp("due_at").toInstant())
                        .list())
                .containsExactly(
                        clock.today().atTime(time).atZone(clock.getZone()).toInstant());
    }
}
