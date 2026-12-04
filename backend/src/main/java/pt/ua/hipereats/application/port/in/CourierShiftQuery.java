package pt.ua.hipereats.application.port.in;

/** Inbound port: the shifts of the logged-in courier (HE-214). */
public interface CourierShiftQuery {

    /**
     * The courier's shifts that start today, the day of the platform clock in Europe/Lisbon, and
     * whether the courier is on one of them now (BR3).
     *
     * @param courierEmail the email of the courier's account
     */
    TodayShifts todayFor(String courierEmail);
}
