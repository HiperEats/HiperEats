package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.ListChargesUseCase;

/** The charges to the hypermarket chain (HE-204, HE-205): the chain manager and the admin list them. */
@RestController
@RequestMapping("/api/v1/charges")
@Tag(name = "Charges", description = "The charges to the hypermarket chain")
public class ChargeController {

    private final ListChargesUseCase charges;

    public ChargeController(ListChargesUseCase charges) {
        this.charges = charges;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('CHAIN_MANAGER', 'ADMIN')")
    @Operation(
            summary = "The charges to the hypermarket chain, the most recent first (chain manager, admin)",
            description = "HE-204: the overtime of the ended uses, charged to the chain through Stripe in test mode"
                    + " (BR7). HE-205: a scooter damaged by negligence or missing when its maintenance ticket is"
                    + " closed, charged at its contract value, once per ticket (BR11). An overtime charge has its"
                    + " bookingId and a null maintenanceTicketId; a damage charge has its maintenanceTicketId and a"
                    + " null bookingId. A charge is PENDING until Stripe answers, then PAID, or FAILED when Stripe refused it"
                    + " or did not answer; a failed charge"
                    + " is not retried in the MVP. Nothing is ever charged to a courier."
                    + " HE-206: each charge names the scooter and the store of the use it is for.")
    @ApiResponse(responseCode = "200", description = "The charges, the most recent first; empty when there are none")
    @ApiResponse(responseCode = "403", description = "Not a chain manager or an admin")
    public List<ChargeResponse> list() {
        return charges.listCharges().stream().map(ChargeResponse::from).toList();
    }
}
