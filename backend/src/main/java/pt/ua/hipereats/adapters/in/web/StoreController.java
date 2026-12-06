package pt.ua.hipereats.adapters.in.web;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.FleetStateQuery;
import pt.ua.hipereats.application.port.in.StoreFleetState;
import pt.ua.hipereats.application.port.in.StoreQuery;
import pt.ua.hipereats.domain.fleet.StoreSummary;

/**
 * The stores of the platform (AGENTS.md, section 5: {@code /stores}), for the forms that choose one:
 * the store of a new courier or technician (admin, HE-267) and of a new scooter (operator); and the
 * fleet state of each store for the operator dashboard (HE-61).
 */
@RestController
@RequestMapping("/api/v1/stores")
public class StoreController {

    private final StoreQuery stores;
    private final FleetStateQuery fleet;

    public StoreController(StoreQuery stores, FleetStateQuery fleet) {
        this.stores = stores;
        this.fleet = fleet;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public List<StoreSummary> list() {
        return stores.listStores();
    }

    /** How many scooters of each store are in each state, and those in maintenance or with low battery (BR8). */
    @GetMapping("/fleet-state")
    @PreAuthorize("hasAnyRole('OPERATOR', 'TECHNICIAN')")
    public List<StoreFleetState> fleetState() {
        return fleet.fleetState();
    }
}
