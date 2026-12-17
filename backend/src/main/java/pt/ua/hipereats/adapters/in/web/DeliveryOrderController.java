package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.OpenOrdersQuery;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;

/** The delivery orders of the simulated order generator that a courier can take (HE-215). */
@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Delivery orders", description = "The simulated delivery orders that the couriers book scooters for")
public class DeliveryOrderController {

    private final OpenOrdersQuery openOrders;

    private final DeliveryRadiusRule radiusRule;

    public DeliveryOrderController(OpenOrdersQuery openOrders, DeliveryRadiusRule radiusRule) {
        this.openOrders = openOrders;
        this.radiusRule = radiusRule;
    }

    /**
     * The logged-in courier sees the open delivery orders of their own store, to choose the one they
     * book a scooter for.
     *
     * @param courier the logged-in courier, whose name is the email of the account
     */
    @GetMapping(params = "open=true")
    @PreAuthorize("hasRole('COURIER')")
    @Operation(
            summary = "The open delivery orders of the courier's store (courier)",
            description = "HE-215: the orders of the order generator for the courier's own store (from the account)"
                    + " that no booking holds, created in the last hour, the newest first. Each one has the distance"
                    + " the platform computed from the store's location, the delivery radius (BR2) and whether the order is within it (a booking for an order beyond it is refused); its id is the orderId sent to list the"
                    + " scooters (GET /api/v1/scooters?available=true), to reserve and to start a use. An order is"
                    + " open again when its reservation expires or is cancelled. Empty when there are none.")
    @ApiResponse(responseCode = "200", description = "The open orders (empty when there are none)")
    @ApiResponse(responseCode = "400", description = "open=true was not sent")
    @ApiResponse(responseCode = "403", description = "Not a courier")
    @Parameter(
            name = "open",
            in = ParameterIn.QUERY,
            required = true,
            description = "Must be true: the orders that no booking holds",
            schema = @Schema(type = "boolean", allowableValues = "true"))
    public List<DeliveryOrderResponse> open(Authentication courier) {
        return openOrders.openOrdersFor(courier.getName()).stream()
                .map(order -> DeliveryOrderResponse.from(order, radiusRule))
                .toList();
    }
}
