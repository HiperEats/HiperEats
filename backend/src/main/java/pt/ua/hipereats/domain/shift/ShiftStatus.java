package pt.ua.hipereats.domain.shift;

/** Where a shift is at a given moment (HE-214, with the bounds of BR3). */
public enum ShiftStatus {
    /** The shift has ended: the moment is at its end or after. */
    PAST,
    /** The moment is inside the shift (BR3). */
    CURRENT,
    /** The shift has not started yet. */
    UPCOMING
}
