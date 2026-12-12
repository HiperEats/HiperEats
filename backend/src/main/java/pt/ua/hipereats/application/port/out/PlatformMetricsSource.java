package pt.ua.hipereats.application.port.out;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import pt.ua.hipereats.application.PlatformMetricsUnavailableException;
import pt.ua.hipereats.domain.metrics.PlatformSlo;

/** Where the platform metrics are kept: Prometheus, which reads them from the backend (HE-478, HE-485). */
public interface PlatformMetricsSource {

    /** How long back the current value of a metric looks, as the alerts of HE-478 do. */
    int WINDOW_MINUTES = 5;

    /**
     * The current value of the metric of each of these SLOs over the last {@link #WINDOW_MINUTES}
     * minutes, in the unit it is measured in: seconds for durations, a fraction (0 to 1) for the server
     * errors. Empty when there were no requests to measure. All are read together, within one deadline.
     *
     * @throws PlatformMetricsUnavailableException when any of them cannot be read
     */
    Map<PlatformSlo, OptionalDouble> current(List<PlatformSlo> slos);
}
