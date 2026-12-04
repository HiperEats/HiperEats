package pt.ua.hipereats.application.port.in;

import java.time.LocalDate;
import java.util.List;

/**
 * The courier's shifts of today (HE-214).
 *
 * @param date    today, the day of the platform clock in Europe/Lisbon
 * @param onShift whether the platform clock is inside one of them (BR3)
 * @param shifts  today's shifts, ordered by start; empty when there is none
 */
public record TodayShifts(LocalDate date, boolean onShift, List<CourierShift> shifts) {

    public TodayShifts {
        shifts = List.copyOf(shifts);
    }
}
