package pt.ua.hipereats;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import pt.ua.hipereats.application.PlatformMetricsUnavailableException;
import pt.ua.hipereats.application.port.out.PlatformMetricsSource;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/**
 * A fake Prometheus for the tests that start the whole application (HE-485): each SLO has the value a
 * scenario sets, in the unit Prometheus measures it (seconds, or a fraction for the errors), or no
 * value; and it can fail on demand. The test application has no Prometheus.
 */
public class FakePlatformMetrics implements PlatformMetricsSource {

    private final Map<PlatformSlo, Double> values = new EnumMap<>(PlatformSlo.class);
    private volatile boolean unavailable;
    private volatile boolean broken;

    public synchronized void measure(PlatformSlo slo, double value) {
        values.put(slo, value);
    }

    public void becomeUnavailable() {
        unavailable = true;
    }

    /** Fails with an exception that no handler knows, as a bug would (HE-1427). */
    public void breakUnexpectedly() {
        broken = true;
    }

    /** No value for any SLO, and reachable again. */
    public synchronized void reset() {
        values.clear();
        unavailable = false;
        broken = false;
    }

    @Override
    public synchronized Map<PlatformSlo, OptionalDouble> current(List<PlatformSlo> slos) {
        if (broken) {
            throw new IllegalStateException("The fake Prometheus is broken");
        }
        if (unavailable) {
            throw new PlatformMetricsUnavailableException("The fake Prometheus is down", null);
        }
        Map<PlatformSlo, OptionalDouble> current = new EnumMap<>(PlatformSlo.class);
        for (PlatformSlo slo : slos) {
            Double value = values.get(slo);
            current.put(slo, value == null ? OptionalDouble.empty() : OptionalDouble.of(value));
        }
        return current;
    }
}
