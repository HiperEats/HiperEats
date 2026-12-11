package pt.ua.hipereats.domain.maintenance;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;

/**
 * A peak of every day, in which the maintenance SLA is shorter (BR9).
 *
 * @param start the first moment of the peak
 * @param end   the first moment after the peak; after {@code start}
 */
public record PeakWindow(LocalTime start, LocalTime end) {

    public PeakWindow {
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("A peak ends after it starts, not " + start + " to " + end);
        }
    }

    /** Reads a window written as {@code 11:30-14:30}. */
    public static PeakWindow parse(String text) {
        String[] times = text.split("-", -1);
        if (times.length != 2) {
            throw new IllegalArgumentException("A peak is written as 11:30-14:30, not '" + text + "'");
        }
        try {
            return new PeakWindow(LocalTime.parse(times[0]), LocalTime.parse(times[1]));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("A peak is written as 11:30-14:30, not '" + text + "'", e);
        }
    }

    /** True from the start of the peak until just before its end. */
    public boolean contains(LocalTime time) {
        return !time.isBefore(start) && time.isBefore(end);
    }
}
