package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.ChangeRulesOfUseUseCase;
import pt.ua.hipereats.application.port.in.GetRulesOfUseUseCase;

/** The rules of use of the chain (HE-483): the chain manager changes them, the admin only reads them. */
@RestController
@RequestMapping("/api/v1/rules")
@Tag(name = "Rules of use", description = "The reservation validity and the low-battery alert level of the chain")
public class RulesOfUseController {

    private final GetRulesOfUseUseCase getRules;
    private final ChangeRulesOfUseUseCase changeRules;

    public RulesOfUseController(GetRulesOfUseUseCase getRules, ChangeRulesOfUseUseCase changeRules) {
        this.getRules = getRules;
        this.changeRules = changeRules;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('CHAIN_MANAGER', 'ADMIN')")
    @Operation(
            summary = "The rules of use in effect (chain manager, admin)",
            description = "HE-483: the reservation validity in minutes (BR5) and the low-battery alert level in"
                    + " percent (BR8), the same for every store. Before the chain manager changes them they are the"
                    + " configured defaults, 15 min and 15 %.")
    @ApiResponse(responseCode = "200", description = "The rules in effect now")
    @ApiResponse(responseCode = "403", description = "Not a chain manager or an admin")
    public RulesOfUseResponse get() {
        return RulesOfUseResponse.from(getRules.get());
    }

    @PutMapping
    @PreAuthorize("hasRole('CHAIN_MANAGER')")
    @Operation(
            summary = "Change the rules of use for every store (chain manager)",
            description = "HE-483: sets the reservation validity (BR5, from 1 to 60 minutes) and the low-battery"
                    + " alert level (BR8, from 1 to 99 %) for every store, and keeps them across restarts. A"
                    + " reservation made before the change keeps the validity it was made with; the end of a use"
                    + " and the fleet state use the new alert level at once. The limits are an assumption of the"
                    + " story, not in the specification.")
    @ApiResponse(responseCode = "200", description = "The new rules, in effect now")
    @ApiResponse(
            responseCode = "400",
            description = "A value is missing, or outside the limits (validity 1 to 60 minutes, alert level 1 to 99 %)")
    @ApiResponse(responseCode = "403", description = "Not a chain manager")
    public RulesOfUseResponse change(@RequestBody RulesOfUseRequest request) {
        return RulesOfUseResponse.from(changeRules.change(request.toDomain()));
    }
}
