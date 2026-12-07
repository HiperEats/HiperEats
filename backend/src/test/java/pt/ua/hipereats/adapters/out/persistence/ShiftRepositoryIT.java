package pt.ua.hipereats.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.shift.Shift;

/** The shifts table on the real PostgreSQL, created by the Flyway migration (HE-214). */
@IntegrationTest
class ShiftRepositoryIT {

    @Autowired
    private ShiftRepository shifts;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private JdbcClient jdbc;

    private FleetTestData data;
    private long rita;
    private long joana;

    private static Instant at(String instant) {
        return Instant.parse(instant);
    }

    private long courier() {
        return accounts.save(UserAccount.newAccount("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER)).id();
    }

    @BeforeEach
    void twoCouriers(@Autowired DataSource dataSource) {
        data = new FleetTestData(dataSource);
        rita = courier();
        joana = courier();
    }

    @Test
    @Requirement("HE-214")
    void whenShiftsStartInTheInterval_thenTheCouriersOwnAreFoundOrderedByStart() {
        data.addShift(rita, at("2026-12-03T18:00:00Z"), at("2026-12-03T22:00:00Z"));
        data.addShift(rita, at("2026-12-03T11:00:00Z"), at("2026-12-03T15:00:00Z"));
        data.addShift(joana, at("2026-12-03T11:00:00Z"), at("2026-12-03T15:00:00Z"));

        List<Shift> found = shifts.findStartingBetween(rita, at("2026-12-03T00:00:00Z"), at("2026-12-04T00:00:00Z"));

        // Each shift comes with its stored id, which a booking keeps (HE-32).
        assertThat(found).allSatisfy(shift -> assertThat(shift.id()).isNotNull());
        assertThat(found)
                .usingRecursiveFieldByFieldElementComparatorIgnoringFields("id")
                .containsExactly(
                        new Shift(rita, at("2026-12-03T11:00:00Z"), at("2026-12-03T15:00:00Z")),
                        new Shift(rita, at("2026-12-03T18:00:00Z"), at("2026-12-03T22:00:00Z")));
    }

    /** The interval includes its start and excludes its end, as a day [00:00, next 00:00). */
    @Test
    @Requirement("HE-214")
    void whenShiftStartsExactlyAtTheEndOfTheInterval_thenItIsNotFound() {
        data.addShift(rita, at("2026-12-03T00:00:00Z"), at("2026-12-03T04:00:00Z"));
        data.addShift(rita, at("2026-12-04T00:00:00Z"), at("2026-12-04T04:00:00Z"));

        assertThat(shifts.findStartingBetween(rita, at("2026-12-03T00:00:00Z"), at("2026-12-04T00:00:00Z")))
                .extracting(Shift::startsAt)
                .containsExactly(at("2026-12-03T00:00:00Z"));
    }

    @Test
    @Requirement("HE-214")
    void whenShiftEndsBeforeItStarts_thenTheDatabaseRefusesIt() {
        Instant start = at("2026-12-03T18:00:00Z");
        Instant end = at("2026-12-03T17:00:00Z");

        assertThatThrownBy(() -> data.addShift(rita, start, end))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Requirement("HE-214")
    void whenShiftEndsWhenItStarts_thenTheDatabaseRefusesIt() {
        Instant start = at("2026-12-03T18:00:00Z");

        assertThatThrownBy(() -> data.addShift(rita, start, start))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Requirement("HE-214")
    void whenCourierAlreadyHasAShiftStartingThen_thenTheDatabaseRefusesTheSecond() {
        data.addShift(rita, at("2026-12-03T18:00:00Z"), at("2026-12-03T22:00:00Z"));

        assertThatThrownBy(() -> data.addShift(rita, at("2026-12-03T18:00:00Z"), at("2026-12-03T23:00:00Z")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** The tests empty the accounts between runs; a courier's shifts go with the account. */
    @Test
    @Requirement("HE-214")
    void whenTheCourierAccountIsDeleted_thenItsShiftsAreDeleted() {
        data.addShift(rita, at("2026-12-03T18:00:00Z"), at("2026-12-03T22:00:00Z"));

        jdbc.sql("DELETE FROM user_accounts WHERE id = :id").param("id", rita).update();

        assertThat(data.countShifts(rita)).isZero();
    }
}
