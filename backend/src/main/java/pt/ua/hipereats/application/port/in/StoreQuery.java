package pt.ua.hipereats.application.port.in;

import java.util.List;
import pt.ua.hipereats.domain.fleet.StoreSummary;

/** Inbound port: the stores of the platform, to choose one in a form (HE-267). */
public interface StoreQuery {

    /** Every store, ordered by name. */
    List<StoreSummary> listStores();
}
