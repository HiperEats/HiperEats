package pt.ua.hipereats.simulator.application;

import java.time.LocalTime;

/** A time of the day from {@code from} (included) to {@code to} (excluded), such as a peak "19:00-22:00". */
public record TimeWindow(LocalTime from, LocalTime to) {

    public TimeWindow {
        if (from == null || to == null || !from.isBefore(to)) {
            throw new IllegalArgumentException("a time window starts before it ends: " + from + "-" + to);
        }
    }

    /** Reads "HH:mm-HH:mm". */
    public static TimeWindow parse(String text) {
        String[] parts = text.strip().split("-");
        if (parts.length != 2) {
            throw new IllegalArgumentException("a time window is HH:mm-HH:mm: " + text);
        }
        return new TimeWindow(LocalTime.parse(parts[0].strip()), LocalTime.parse(parts[1].strip()));
    }

    public boolean contains(LocalTime time) {
        return !time.isBefore(from) && time.isBefore(to);
    }
}
