package pt.ua.hipereats.domain.report;

import java.time.Instant;
import java.util.Objects;

/**
 * When a use of a scooter started and ended, for the KPIs (HE-484).
 *
 * @param endedAt null while the use is in progress
 */
public record UseTime(Instant startedAt, Instant endedAt) {

    public UseTime {
        Objects.requireNonNull(startedAt, "startedAt");
    }
}
