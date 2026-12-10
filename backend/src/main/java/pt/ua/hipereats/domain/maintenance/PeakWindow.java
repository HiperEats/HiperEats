package pt.ua.hipereats.domain.maintenance;

import java.time.LocalTime;

/**
 * A peak of every day, in which the maintenance SLA is shorter (BR9).
 *
 * @param start the first moment of the peak
 * @param end   the first moment after the peak; after {@code start}
 */
public record PeakWindow(LocalTime start, LocalTime end) {

    // HE-200: stubs, nothing is checked or read yet.

    /** Reads a window written as {@code 11:30-14:30}. */
    public static PeakWindow parse(String text) {
        return new PeakWindow(LocalTime.MIN, LocalTime.MAX);
    }

    /** True from the start of the peak until just before its end. */
    public boolean contains(LocalTime time) {
        return false;
    }
}
