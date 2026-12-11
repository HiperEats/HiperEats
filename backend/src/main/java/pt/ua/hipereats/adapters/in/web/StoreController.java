package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Stores", description = "The stores of the chain and the state of their fleet")
public class StoreController {

    private final StoreQuery stores;
    private final FleetStateQuery fleet;

    public StoreController(StoreQuery stores, FleetStateQuery fleet) {
        this.stores = stores;
        this.fleet = fleet;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    @Operation(
            summary = "List the stores, in order of name (admin and operator)",
            description =
                    "HE-29 and HE-35: the stores of the chain, for the admin to choose the store of a courier or technician and for the operator to choose where to register a scooter.")
    @ApiResponse(responseCode = "200", description = "The stores")
    @ApiResponse(responseCode = "403", description = "Not an admin or an operator")
    public List<StoreSummary> list() {
        return stores.listStores();
    }

    /** How many scooters of each store are in each state, and those in maintenance or with low battery (BR8). */
    @GetMapping("/fleet-state")
    @PreAuthorize("hasAnyRole('OPERATOR', 'TECHNICIAN')")
    @Operation(
            summary = "Count the scooters of each store in each state (operator and technician)",
            description =
                    "HE-61: how many scooters of each store are in each state, and which are in maintenance or have low battery (BR8), so that the operator and the technicians see where the fleet needs them.")
    @ApiResponse(responseCode = "200", description = "The fleet state of each store")
    @ApiResponse(responseCode = "403", description = "Not an operator or a technician")
    public List<StoreFleetState> fleetState() {
        return fleet.fleetState();
    }
}
