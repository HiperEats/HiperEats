package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import pt.ua.hipereats.application.port.in.AvailableScootersQuery;
import pt.ua.hipereats.application.port.in.ChangeScooterStateUseCase;
import pt.ua.hipereats.application.port.in.RegisterScooterUseCase;
import pt.ua.hipereats.application.port.in.RetireScooterUseCase;
import pt.ua.hipereats.application.port.in.ScooterQuery;
import pt.ua.hipereats.application.port.in.UnacknowledgedUnlocksQuery;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;

/**
 * REST resource of the fleet's scooters. Only an operator registers scooters and changes their
 * state; any logged-in user can look one up.
 */
@RestController
@RequestMapping("/api/v1/scooters")
@Tag(name = "Scooters", description = "The scooters of the fleet")
public class ScooterController {

    private final RegisterScooterUseCase registerScooter;
    private final ScooterQuery scooterQuery;
    private final ChangeScooterStateUseCase changeScooterState;
    private final RetireScooterUseCase retireScooter;
    private final AvailableScootersQuery availableScooters;
    private final UnacknowledgedUnlocksQuery unacknowledgedUnlocks;

    public ScooterController(
            RegisterScooterUseCase registerScooter,
            ScooterQuery scooterQuery,
            ChangeScooterStateUseCase changeScooterState,
            RetireScooterUseCase retireScooter,
            AvailableScootersQuery availableScooters,
            UnacknowledgedUnlocksQuery unacknowledgedUnlocks) {
        this.registerScooter = registerScooter;
        this.scooterQuery = scooterQuery;
        this.changeScooterState = changeScooterState;
        this.retireScooter = retireScooter;
        this.availableScooters = availableScooters;
        this.unacknowledgedUnlocks = unacknowledgedUnlocks;
    }

    /** The operator registers a scooter at a store (HE-29); it starts inactive. */
    @PostMapping
    @PreAuthorize("hasRole('OPERATOR')")
    @Operation(
            summary = "Register a scooter at a store; it starts inactive (operator)",
            description =
                    "HE-29: the operator adds a scooter of the fleet to a store. It starts INACTIVE (BR13) and the operator activates it with PATCH /api/v1/scooters/{code}. The code is part of the scooter's URL and of its MQTT topic.")
    @ApiResponse(responseCode = "201", description = "Scooter registered; Location has its address")
    @ApiResponse(
            responseCode = "400",
            description =
                    "Invalid scooter: a code of 1 to 32 letters, digits or hyphens, the type and the store are required")
    @ApiResponse(responseCode = "403", description = "Not an operator")
    @ApiResponse(responseCode = "404", description = "The store does not exist")
    @ApiResponse(responseCode = "409", description = "The code is already used by another scooter")
    @ApiResponse(responseCode = "422", description = "The store is at its fleet capacity")
    public ResponseEntity<ScooterResponse> register(@RequestBody RegisterScooterRequest request) {
        Scooter scooter = registerScooter.register(request.toCommand());
        URI location = UriComponentsBuilder.fromPath("/api/v1/scooters/{code}")
                .buildAndExpand(scooter.code())
                .encode()
                .toUri();
        return ResponseEntity.created(location).body(ScooterResponse.from(scooter));
    }

    @GetMapping("/{code}")
    @Operation(
            summary = "Find a scooter by its code",
            description =
                    "HE-29: the scooter with its type, store and state, as the Location of a new scooter points to it.")
    @ApiResponse(responseCode = "200", description = "The scooter")
    @ApiResponse(responseCode = "404", description = "No scooter with this code")
    public ScooterResponse find(
            @Parameter(description = "The code of the scooter, as registered: 1 to 32 letters, digits or hyphens")
                    @PathVariable
                    String code) {
        return scooterQuery
                .findByCode(code)
                .map(ScooterResponse::from)
                .orElseThrow(() -> new ScooterNotFoundException(code));
    }

    /**
     * The operator changes the scooter's state: {@code AVAILABLE} activates it and {@code INACTIVE}
     * deactivates it (HE-30), and {@code RETIRED} retires it (HE-37). The other states are reached
     * through bookings and maintenance, so they are refused here with {@code 400}; a change the
     * scooter's current state does not allow is refused with {@code 409}.
     */
    @PatchMapping("/{code}")
    @PreAuthorize("hasRole('OPERATOR')")
    @Operation(
            summary = "Activate, deactivate or retire a scooter (operator)",
            description =
                    "HE-30 and HE-37: the operator sets the state AVAILABLE (activate, from INACTIVE), INACTIVE (deactivate, from AVAILABLE or MAINTENANCE) or RETIRED (retire, from INACTIVE; final). The other states come from bookings and maintenance, so they cannot be set here.")
    @ApiResponse(responseCode = "200", description = "The scooter in its new state")
    @ApiResponse(
            responseCode = "400",
            description = "A state the operator cannot set (only AVAILABLE, INACTIVE or RETIRED)")
    @ApiResponse(responseCode = "403", description = "Not an operator")
    @ApiResponse(responseCode = "404", description = "No scooter with this code")
    @ApiResponse(responseCode = "409", description = "The scooter's current state does not allow this change")
    public ScooterResponse changeState(
            @Parameter(description = "The code of the scooter, as registered: 1 to 32 letters, digits or hyphens")
                    @PathVariable
                    String code,
            @RequestBody ChangeScooterStateRequest request) {
        Scooter scooter = switch (request.state()) {
            case AVAILABLE -> changeScooterState.activate(code);
            case INACTIVE -> changeScooterState.deactivate(code);
            case RETIRED -> retireScooter.retire(code);
            default ->
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "The operator can only set the state to AVAILABLE, INACTIVE or RETIRED");
        };
        return ScooterResponse.from(scooter);
    }

    /**
     * GET /api/v1/scooters has two listings, one handler each, chosen by their filter. The API description
     * keeps one operation per path and verb, so both handlers carry the same summary, description and status
     * codes, and each listing is explained inside the description.
     */
    private static final String LISTINGS_SUMMARY =
            "Scooters: the available ones for a delivery (courier), or those with an unlock command unacknowledged (operator, technician)";

    private static final String LISTINGS_DESCRIPTION =
            "Two listings share this path; the filter selects one, and exactly one of available=true or unlockPending=true must be sent (both, or none, answer 400). "
                    + "available=true (HE-31, courier): the AVAILABLE scooters of the courier's own store (from the account, never from the request) whose battery covers the round trip with its margin (BR1) and whose type serves the distance (BR14); needs orderId, a delivery order of the courier's store (HE-215), whose distance is used. "
                    + "unlockPending=true (HE-63, operator and technician): the scooters whose latest unlock command got no acknowledgement after its last attempt (BR12, HE-196), with their store and when the command was first sent, the longest waiting first; a command acknowledged later leaves the list.";

    /**
     * The courier sees the available scooters of their own store that can serve a delivery order:
     * its distance (HE-31, BR1, BR14, HE-215). The store is the one on the courier's account (HE-35); a store sent
     * in the request is ignored. Each role lists scooters through its own filter on this resource;
     * without {@code available=true} this method does not answer (400).
     *
     * @param courier the logged-in courier, whose name is the email of the account
     */
    // Each listing excludes the other's filter: a request with both matches neither and gets a 400,
    // not an ambiguous mapping (500).
    @GetMapping(params = {"available=true", "!unlockPending"})
    @PreAuthorize("hasRole('COURIER')")
    @Operation(summary = LISTINGS_SUMMARY, description = LISTINGS_DESCRIPTION)
    @ApiResponse(
            responseCode = "200",
            description =
                    "The scooters of the listing: the available ones, or those with an unacknowledged unlock command (empty when there are none)")
    @ApiResponse(
            responseCode = "400",
            description =
                    "available=true: orderId is missing or not greater than 0; or both filters, or none, were sent")
    @ApiResponse(
            responseCode = "403",
            description = "available=true: not a courier; unlockPending=true: not an operator or a technician")
    @ApiResponse(responseCode = "404", description = "available=true: no delivery order with this id")
    @ApiResponse(responseCode = "422", description = "available=true: the delivery order is for another store")
    @Parameter(
            name = "available",
            in = ParameterIn.QUERY,
            required = true,
            description = "Must be true: this filter is what selects this listing",
            schema = @Schema(type = "boolean", allowableValues = "true"))
    public List<AvailableScooterResponse> available(
            @Parameter(description = "The id of a delivery order of the courier's store (HE-215)") @RequestParam
                    long orderId,
            Authentication courier) {
        if (orderId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "orderId must be greater than 0");
        }
        return availableScooters.availableForOrder(courier.getName(), orderId).stream()
                .map(AvailableScooterResponse::from)
                .toList();
    }

    /**
     * The operator and the technicians see the scooters whose unlock command the scooter never
     * acknowledged, so that they can act before a courier is left waiting (HE-63, BR12).
     */
    @GetMapping(params = {"unlockPending=true", "!available"})
    @PreAuthorize("hasAnyRole('OPERATOR', 'TECHNICIAN')")
    @Operation(summary = LISTINGS_SUMMARY, description = LISTINGS_DESCRIPTION)
    @ApiResponse(
            responseCode = "200",
            description =
                    "The scooters of the listing: the available ones, or those with an unacknowledged unlock command (empty when there are none)")
    @ApiResponse(
            responseCode = "400",
            description =
                    "available=true: orderId is missing or not greater than 0; or both filters, or none, were sent")
    @ApiResponse(
            responseCode = "403",
            description = "available=true: not a courier; unlockPending=true: not an operator or a technician")
    @Parameter(
            name = "unlockPending",
            in = ParameterIn.QUERY,
            // Not required: GET /api/v1/scooters is one operation in the API description, and the
            // couriers' listing (available=true, HE-31) leaves this filter out.
            required = false,
            description =
                    "true lists the scooters with an unacknowledged unlock command (HE-63, operators and technicians), and then available and orderId are not sent; left out by the available scooters listing (HE-31). Exactly one of available=true or unlockPending=true selects the listing.",
            schema = @Schema(type = "boolean", allowableValues = "true"))
    public List<UnacknowledgedUnlockResponse> unlockPending() {
        return unacknowledgedUnlocks.unacknowledgedUnlocks().stream()
                .map(UnacknowledgedUnlockResponse::from)
                .toList();
    }
}
