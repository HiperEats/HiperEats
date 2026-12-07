package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestClock;

/**
 * Steps of {@code HE-214_see_my_shift.feature}. Shifts are loaded as data (no endpoint creates
 * them), for the account of the user who logged in; the courier then asks for them through the API.
 */
public class SeeMyShiftSteps {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final TestClock clock;
    private final FleetTestData data;
    private final JdbcClient jdbc;

    private ResponseSpec response;
    private ShiftsBody shifts;

    public SeeMyShiftSteps(RestTestClient client, AccountSteps accounts, TestClock clock, DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.clock = clock;
        this.data = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    private long loggedInAccount() {
        return jdbc.sql("SELECT id FROM user_accounts WHERE email = :email")
                .param("email", accounts.loggedInEmail())
                .query(Long.class)
                .single();
    }

    private void shift(LocalDate day, LocalTime from, LocalTime to) {
        data.addShift(
                loggedInAccount(),
                day.atTime(from).atZone(LISBON).toInstant(),
                day.atTime(to).atZone(LISBON).toInstant());
    }

    @Given("the courier has a shift today from {time} to {time}")
    public void theCourierHasAShiftToday(LocalTime from, LocalTime to) {
        shift(clock.today(), from, to);
    }

    @Given("the courier has a shift tomorrow from {time} to {time}")
    public void theCourierHasAShiftTomorrow(LocalTime from, LocalTime to) {
        shift(clock.today().plusDays(1), from, to);
    }

    @When("the courier asks for their shift")
    @When("the user asks for their shift")
    public void asksForTheirShift() {
        response = client.get()
                .uri("/api/v1/couriers/me/shift")
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange();
    }

    private ShiftsBody shifts() {
        if (shifts == null) {
            shifts = response.expectStatus()
                    .isOk()
                    .returnResult(ShiftsBody.class)
                    .getResponseBody();
        }
        return shifts;
    }

    private static LocalTime inLisbon(OffsetDateTime moment) {
        return moment.atZoneSameInstant(LISBON).toLocalTime();
    }

    @Then("the courier sees a shift today from {time} to {time}")
    public void theCourierSeesAShiftToday(LocalTime from, LocalTime to) {
        assertThat(shifts().shifts()).anySatisfy(shift -> {
            assertThat(shift.startsAt().atZoneSameInstant(LISBON).toLocalDate()).isEqualTo(clock.today());
            assertThat(inLisbon(shift.startsAt())).isEqualTo(from);
            assertThat(inLisbon(shift.endsAt())).isEqualTo(to);
        });
    }

    @Then("the courier is told they have no shift today")
    public void theCourierIsToldTheyHaveNoShiftToday() {
        assertThat(shifts().shifts()).isEmpty();
        assertThat(shifts().onShift()).isFalse();
    }

    @Then("the courier is on shift")
    public void theCourierIsOnShift() {
        assertThat(shifts().onShift()).isTrue();
    }

    @Then("the courier is not on shift")
    public void theCourierIsNotOnShift() {
        assertThat(shifts().onShift()).isFalse();
    }

    @Then("the courier sees today's date")
    public void theCourierSeesTodaysDate() {
        assertThat(shifts().date()).isEqualTo(clock.today());
    }

    /** The words of the feature for each status of a shift. */
    private static final Map<String, String> STATUS =
            Map.of("over", "PAST", "in progress", "CURRENT", "still to come", "UPCOMING");

    @ParameterType("over|in progress|still to come")
    public String shiftStatus(String words) {
        return STATUS.get(words);
    }

    @Then("the shift from {time} to {time} is {shiftStatus}")
    public void theShiftIs(LocalTime from, LocalTime to, String status) {
        assertThat(shifts().shifts())
                .filteredOn(shift -> inLisbon(shift.startsAt()).equals(from)
                        && inLisbon(shift.endsAt()).equals(to))
                .singleElement()
                .extracting(ShiftBody::status)
                .isEqualTo(status);
    }

    @Then("the shift is refused because the user is not a courier")
    public void theShiftIsRefusedBecauseTheUserIsNotACourier() {
        response.expectStatus().isEqualTo(HttpStatus.FORBIDDEN);
    }

    /** The answer of GET /api/v1/couriers/me/shift. */
    record ShiftsBody(LocalDate date, boolean onShift, List<ShiftBody> shifts) {}

    record ShiftBody(OffsetDateTime startsAt, OffsetDateTime endsAt, String status) {}
}
