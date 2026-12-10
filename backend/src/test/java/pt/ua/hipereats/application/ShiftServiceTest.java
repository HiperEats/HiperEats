package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.CourierShift;
import pt.ua.hipereats.application.port.in.TodayShifts;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.shift.Shift;
import pt.ua.hipereats.domain.shift.ShiftStatus;

class ShiftServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String RITA = "rita@example.test";
    private static final long RITA_ID = 1L;
    private static final String JOANA = "joana@example.test";
    private static final long JOANA_ID = 2L;

    /** The shifts of every courier; the query on PostgreSQL is covered by {@code ShiftRepositoryIT}. */
    private static final class InMemoryShifts implements ShiftRepository {
        private final List<Shift> shifts = new ArrayList<>();

        @Override
        public List<Shift> findStartingBetween(long courierId, Instant from, Instant to) {
            return shifts.stream()
                    .filter(s -> s.courierId() == courierId)
                    .filter(s -> !s.startsAt().isBefore(from) && s.startsAt().isBefore(to))
                    .sorted(Comparator.comparing(Shift::startsAt))
                    .toList();
        }
    }

    /** The couriers' accounts; the service only finds the courier by email. */
    private static final class InMemoryAccounts implements UserAccountRepository {
        private final Map<String, UserAccount> accounts = new HashMap<>();

        void courier(long id, String email) {
            accounts.put(email, new UserAccount(id, email, "Courier", Role.COURIER, 1L, true, null));
        }

        @Override
        public Optional<UserAccount> findByEmail(String email) {
            return Optional.ofNullable(accounts.get(email));
        }

        @Override
        public Optional<UserAccount> findById(long id) {
            throw new UnsupportedOperationException("the service finds the courier by email");
        }

        @Override
        public UserAccount save(UserAccount account) {
            throw new UnsupportedOperationException("the service does not change accounts");
        }

        @Override
        public List<UserAccount> lockActiveAdmins() {
            throw new UnsupportedOperationException("the service does not read admins");
        }

        @Override
        public List<UserAccount> findAll() {
            throw new UnsupportedOperationException("the service finds the courier by email");
        }

        @Override
        public boolean anyAdmin() {
            throw new UnsupportedOperationException("the service does not read admins");
        }
    }

    private final InMemoryShifts shifts = new InMemoryShifts();
    private final InMemoryAccounts accounts = new InMemoryAccounts();

    {
        accounts.courier(RITA_ID, RITA);
        accounts.courier(JOANA_ID, JOANA);
    }

    private static Instant lisbon(String date, String time) {
        return LocalDate.parse(date)
                .atTime(LocalTime.parse(time))
                .atZone(LISBON)
                .toInstant();
    }

    private void shift(long courierId, String date, String from, String to) {
        shifts.shifts.add(new Shift(courierId, lisbon(date, from), lisbon(date, to)));
    }

    /** The service with the platform clock fixed at this moment, in Europe/Lisbon. */
    private ShiftService serviceAt(String date, String time) {
        return new ShiftService(shifts, accounts, Clock.fixed(lisbon(date, time), LISBON));
    }

    @Test
    @Requirement("HE-214")
    void whenCourierHasTwoShiftsToday_thenBothAreListedInLisbonTime() {
        shift(RITA_ID, "2026-12-03", "18:00", "22:00");
        shift(RITA_ID, "2026-12-03", "11:00", "15:00");

        TodayShifts today = serviceAt("2026-12-03", "09:00").todayFor(RITA);

        assertThat(today.onShift()).isFalse();
        assertThat(today.shifts())
                .containsExactly(
                        new CourierShift(
                                OffsetDateTime.parse("2026-12-03T11:00:00Z"),
                                OffsetDateTime.parse("2026-12-03T15:00:00Z"),
                                ShiftStatus.UPCOMING),
                        new CourierShift(
                                OffsetDateTime.parse("2026-12-03T18:00:00Z"),
                                OffsetDateTime.parse("2026-12-03T22:00:00Z"),
                                ShiftStatus.UPCOMING));
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: at 16:00, the shift 11:00 to 15:00 is over and the shift 18:00 to 22:00 is still to come")
    void whenTheClockIsBetweenTwoShifts_thenTheFirstIsPastAndTheSecondUpcoming() {
        shift(RITA_ID, "2026-12-03", "11:00", "15:00");
        shift(RITA_ID, "2026-12-03", "18:00", "22:00");

        TodayShifts today = serviceAt("2026-12-03", "16:00").todayFor(RITA);

        assertThat(today.shifts())
                .extracting(CourierShift::status)
                .containsExactly(ShiftStatus.PAST, ShiftStatus.UPCOMING);
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: at 19:00, the shift 11:00 to 15:00 is over and the shift 18:00 to 22:00 is in progress")
    void whenTheClockIsInsideTheSecondShift_thenTheFirstIsPastAndTheSecondCurrent() {
        shift(RITA_ID, "2026-12-03", "11:00", "15:00");
        shift(RITA_ID, "2026-12-03", "18:00", "22:00");

        TodayShifts today = serviceAt("2026-12-03", "19:00").todayFor(RITA);

        assertThat(today.shifts())
                .extracting(CourierShift::status)
                .containsExactly(ShiftStatus.PAST, ShiftStatus.CURRENT);
    }

    @Test
    @Requirement("HE-214")
    void whenTheCourierAsks_thenTheAnswerCarriesTodaysDate() {
        assertThat(serviceAt("2026-12-03", "12:00").todayFor(RITA).date()).isEqualTo(LocalDate.of(2026, 12, 3));
    }

    /** At 00:30 in Lisbon in summer it is still the day before in UTC: the date is Lisbon's. */
    @Test
    @Requirement("HE-214")
    void whenItIsJustAfterMidnightInLisbonInSummer_thenTheDateIsTheDayInLisbon() {
        assertThat(serviceAt("2026-07-15", "00:30").todayFor(RITA).date()).isEqualTo(LocalDate.of(2026, 7, 15));
    }

    @Test
    @Requirement("HE-214")
    void whenShiftsAreYesterdayOrTomorrow_thenTheyAreNotListed() {
        shift(RITA_ID, "2026-12-02", "18:00", "22:00");
        shift(RITA_ID, "2026-12-04", "11:00", "15:00");

        TodayShifts today = serviceAt("2026-12-03", "12:00").todayFor(RITA);

        assertThat(today.shifts()).isEmpty();
        assertThat(today.onShift()).isFalse();
    }

    @Test
    @Requirement("HE-214")
    void whenAnotherCourierHasAShiftToday_thenItIsNotListed() {
        shift(JOANA_ID, "2026-12-03", "18:00", "22:00");

        assertThat(serviceAt("2026-12-03", "12:00").todayFor(RITA).shifts()).isEmpty();
    }

    /**
     * In summer Lisbon is UTC+1: a shift at 00:30 in Lisbon starts on the day before in UTC, and is
     * still a shift of today; times keep their Lisbon offset.
     */
    @Test
    @Requirement("HE-214")
    void whenTheDayIsInSummer_thenTodayIsTheDayInLisbon() {
        shift(RITA_ID, "2026-07-15", "00:30", "04:00");
        shift(RITA_ID, "2026-07-14", "23:30", "23:59");

        TodayShifts today = serviceAt("2026-07-15", "12:00").todayFor(RITA);

        assertThat(today.shifts())
                .containsExactly(new CourierShift(
                        OffsetDateTime.parse("2026-07-15T00:30:00+01:00"),
                        OffsetDateTime.parse("2026-07-15T04:00:00+01:00"),
                        ShiftStatus.PAST));
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: at 18:00 the courier with a shift 18:00 to 22:00 is on shift")
    void whenTheClockIsAtTheStartOfTheShift_thenTheCourierIsOnShift() {
        shift(RITA_ID, "2026-12-03", "18:00", "22:00");

        assertThat(serviceAt("2026-12-03", "18:00").todayFor(RITA).onShift()).isTrue();
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: at 22:00 the courier with a shift 18:00 to 22:00 is no longer on shift")
    void whenTheClockIsAtTheEndOfTheShift_thenTheCourierIsNotOnShift() {
        shift(RITA_ID, "2026-12-03", "18:00", "22:00");

        TodayShifts today = serviceAt("2026-12-03", "22:00").todayFor(RITA);

        assertThat(today.onShift()).isFalse();
        assertThat(today.shifts()).hasSize(1);
    }

    @Test
    @Requirement("HE-214")
    @DisplayName("BR3: with shifts 11:00 to 15:00 and 18:00 to 22:00, at 19:00 the courier is on shift")
    void whenTheClockIsInsideTheSecondShiftOfTheDay_thenTheCourierIsOnShift() {
        shift(RITA_ID, "2026-12-03", "11:00", "15:00");
        shift(RITA_ID, "2026-12-03", "18:00", "22:00");

        assertThat(serviceAt("2026-12-03", "19:00").todayFor(RITA).onShift()).isTrue();
    }

    /**
     * 29 March 2026 has 23 hours in Lisbon (the clocks go forward): "today" ends at the next midnight
     * in Lisbon, not 24 hours after the last one.
     */
    @Test
    @Requirement("HE-214")
    void whenTheClocksGoForwardToday_thenAShiftAfterMidnightIsNotOfToday() {
        shift(RITA_ID, "2026-03-29", "23:00", "23:30");
        shift(RITA_ID, "2026-03-30", "00:30", "04:00");

        TodayShifts today = serviceAt("2026-03-29", "12:00").todayFor(RITA);

        assertThat(today.shifts())
                .extracting(CourierShift::startsAt)
                .containsExactly(OffsetDateTime.parse("2026-03-29T23:00:00+01:00"));
    }

    /** Not reached through the API, where a token without an account is refused before. */
    @Test
    @Requirement("HE-214")
    void whenEmailHasNoAccount_thenThereIsNoShift() {
        shift(RITA_ID, "2026-12-03", "18:00", "22:00");

        TodayShifts today = serviceAt("2026-12-03", "19:00").todayFor("unknown@example.test");

        assertThat(today.shifts()).isEmpty();
        assertThat(today.onShift()).isFalse();
    }
}
