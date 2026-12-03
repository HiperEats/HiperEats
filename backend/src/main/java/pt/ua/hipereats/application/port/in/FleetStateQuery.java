package pt.ua.hipereats.application.port.in;

import java.util.List;

/** Inbound port: the fleet state of every store, for the operator dashboard (HE-61). */
public interface FleetStateQuery {

    /** One entry per store, ordered by store name; a store without scooters is listed with zeros. */
    List<StoreFleetState> fleetState();
}
