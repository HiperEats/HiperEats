package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;
import pt.ua.hipereats.application.port.in.FleetStateQuery;
import pt.ua.hipereats.application.port.in.RegisterStoreUseCase;
import pt.ua.hipereats.application.port.in.StoreDetailsQuery;
import pt.ua.hipereats.application.port.in.StoreFleetState;
import pt.ua.hipereats.application.port.in.StoreQuery;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.StoreNotFoundException;
import pt.ua.hipereats.domain.fleet.StoreSummary;

/**
 * The stores of the platform (AGENTS.md, section 5: {@code /stores}), for the forms that choose one:
 * the store of a new courier or technician (admin, HE-267) and of a new scooter (operator); the fleet
 * state of each store for the operator dashboard (HE-61); and the registration of a store by the
 * operator (HE-859).
 */
@RestController
@RequestMapping("/api/v1/stores")
@Tag(name = "Stores", description = "The stores of the chain and the state of their fleet")
public class StoreController {

    private final StoreQuery stores;
    private final FleetStateQuery fleet;
    private final RegisterStoreUseCase registerStore;
    private final StoreDetailsQuery storeDetails;

    public StoreController(
            StoreQuery stores,
            FleetStateQuery fleet,
            RegisterStoreUseCase registerStore,
            StoreDetailsQuery storeDetails) {
        this.stores = stores;
        this.fleet = fleet;
        this.registerStore = registerStore;
        this.storeDetails = storeDetails;
    }

    /** The operator registers a store of the chain (HE-859); it can then receive scooters (BR13). */
    @PostMapping
    @PreAuthorize("hasRole('OPERATOR')")
    @Operation(
            summary = "Register a store with its address, location and fleet capacity (operator)",
            description =
                    "HE-859: the operator adds a store of the chain, so that its scooters can be registered (HE-29) up to its fleet capacity (BR13) and its couriers can get accounts (HE-35). Its location is the centre of its parking area (BR12) and of its delivery radius (BR2). The name is unique whatever the case.")
    @ApiResponse(responseCode = "201", description = "Store registered; Location is the URL of the store")
    @ApiResponse(
            responseCode = "400",
            description =
                    "Invalid store: a name of 1 to 100 characters, an address of 1 to 200, a latitude from -90 to 90, a longitude from -180 to 180 and a fleet capacity of at least 1 are required")
    @ApiResponse(responseCode = "403", description = "Not an operator")
    @ApiResponse(responseCode = "409", description = "Another store already has this name, whatever the case")
    public ResponseEntity<StoreResponse> register(@RequestBody RegisterStoreRequest request) {
        RegisteredStore store = registerStore.register(request.toStore());
        URI location = UriComponentsBuilder.fromPath("/api/v1/stores/{id}")
                .buildAndExpand(store.id())
                .toUri();
        return ResponseEntity.created(location).body(StoreResponse.from(store));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    @Operation(
            summary = "Find a store by its id (admin and operator)",
            description =
                    "HE-859: the store with its address, location and fleet capacity, as the Location of a new store points to it.")
    @ApiResponse(responseCode = "200", description = "The store")
    @ApiResponse(responseCode = "403", description = "Not an admin or an operator")
    @ApiResponse(responseCode = "404", description = "No store with this id")
    public StoreResponse find(@Parameter(description = "The id of the store") @PathVariable long id) {
        return storeDetails.findStore(id).map(StoreResponse::from).orElseThrow(() -> new StoreNotFoundException(id));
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
