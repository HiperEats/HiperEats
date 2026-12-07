package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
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
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;

/**
 * REST resource of the fleet's scooters. Only an operator registers scooters and changes their
 * state; any logged-in user can look one up.
 */
@RestController
@RequestMapping("/api/v1/scooters")
public class ScooterController {

    private final RegisterScooterUseCase registerScooter;
    private final ScooterQuery scooterQuery;
    private final ChangeScooterStateUseCase changeScooterState;
    private final RetireScooterUseCase retireScooter;
    private final AvailableScootersQuery availableScooters;

    public ScooterController(
            RegisterScooterUseCase registerScooter,
            ScooterQuery scooterQuery,
            ChangeScooterStateUseCase changeScooterState,
            RetireScooterUseCase retireScooter,
            AvailableScootersQuery availableScooters) {
        this.registerScooter = registerScooter;
        this.scooterQuery = scooterQuery;
        this.changeScooterState = changeScooterState;
        this.retireScooter = retireScooter;
        this.availableScooters = availableScooters;
    }

    /** The operator registers a scooter at a store (HE-29); it starts inactive. */
    @PostMapping
    @PreAuthorize("hasRole('OPERATOR')")
    public ResponseEntity<ScooterResponse> register(@RequestBody RegisterScooterRequest request) {
        Scooter scooter = registerScooter.register(request.toCommand());
        URI location = UriComponentsBuilder.fromPath("/api/v1/scooters/{code}")
                .buildAndExpand(scooter.code())
                .encode()
                .toUri();
        return ResponseEntity.created(location).body(ScooterResponse.from(scooter));
    }

    @GetMapping("/{code}")
    public ScooterResponse find(@PathVariable String code) {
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
    public ScooterResponse changeState(@PathVariable String code, @RequestBody ChangeScooterStateRequest request) {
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
     * The courier sees the available scooters of their own store that can serve a delivery at this
     * distance (HE-31, BR1, BR14). The store is the one on the courier's account (HE-35); a store sent
     * in the request is ignored. Each role lists scooters through its own filter on this resource;
     * without {@code available=true} this method does not answer (400).
     *
     * @param courier the logged-in courier, whose name is the email of the account
     */
    @GetMapping(params = "available=true")
    @PreAuthorize("hasRole('COURIER')")
    public List<AvailableScooterResponse> available(
            @RequestParam BigDecimal deliveryDistanceKm, Authentication courier) {
        if (deliveryDistanceKm.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "deliveryDistanceKm must be greater than 0");
        }
        return availableScooters.availableFor(courier.getName(), deliveryDistanceKm).stream()
                .map(AvailableScooterResponse::from)
                .toList();
    }
}
