package pt.ua.hipereats.application.port.in;

import java.util.List;

/**
 * The courier's shifts of today (HE-214).
 *
 * @param onShift whether the platform clock is inside one of them (BR3)
 * @param shifts  today's shifts, ordered by start; empty when there is none
 */
public record TodayShifts(boolean onShift, List<CourierShift> shifts) {

    public TodayShifts {
        shifts = List.copyOf(shifts);
    }
}
