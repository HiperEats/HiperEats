package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.CourierShift;
import pt.ua.hipereats.application.port.in.CourierShiftQuery;
import pt.ua.hipereats.application.port.in.TodayShifts;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.shift.Shift;

/** The courier's shifts (HE-214). Days and times are those of Europe/Lisbon, the platform's zone. */
@Service
public class ShiftService implements CourierShiftQuery {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    private final ShiftRepository shifts;
    private final UserAccountRepository accounts;
    private final Clock clock;

    public ShiftService(ShiftRepository shifts, UserAccountRepository accounts, Clock clock) {
        this.shifts = shifts;
        this.accounts = accounts;
        this.clock = clock;
    }

    /**
     * Today runs from midnight to the next midnight in Lisbon, so it lasts 23 or 25 hours on the days
     * the clocks change. A courier with no account has no shift.
     */
    @Override
    @Transactional(readOnly = true)
    public TodayShifts todayFor(String courierEmail) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, LISBON);
        List<Shift> todays = accounts.findByEmail(courierEmail)
                .map(courier -> shifts.findStartingBetween(
                        courier.id(),
                        today.atStartOfDay(LISBON).toInstant(),
                        today.plusDays(1).atStartOfDay(LISBON).toInstant()))
                .orElse(List.of());
        boolean onShift = todays.stream().anyMatch(shift -> shift.covers(now));
        return new TodayShifts(
                today,
                onShift,
                todays.stream()
                        .map(shift -> new CourierShift(
                                OffsetDateTime.ofInstant(shift.startsAt(), LISBON),
                                OffsetDateTime.ofInstant(shift.endsAt(), LISBON),
                                shift.statusAt(now)))
                        .toList());
    }
}
