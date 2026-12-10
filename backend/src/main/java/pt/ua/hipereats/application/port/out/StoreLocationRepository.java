package pt.ua.hipereats.application.port.out;

import java.util.List;

/** Outbound port: the positions of the stores (HE-34). */
public interface StoreLocationRepository {

    /** Every store that has a position; a store without one is left out. */
    List<StoreLocation> findLocated();
}
