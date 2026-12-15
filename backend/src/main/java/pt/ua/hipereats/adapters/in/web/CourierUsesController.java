package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.CourierUsesQuery;

/**
 * The logged-in courier's uses for the courier dashboard (HE-39). Shares {@code GET /api/v1/bookings} with
 * the active booking of {@link EndUseController}, which answers when {@code active=true} is sent (Spring
 * gives the handler whose parameters match the request). Both handlers take their summary, description and
 * 200 from the constants of this class, because the API description has one operation per path and method.
 */
@RestController
@RequestMapping("/api/v1/bookings")
@Tag(name = "Bookings", description = "The couriers' bookings of scooters")
public class CourierUsesController {

    /** The summary of the listings of GET /api/v1/bookings, shared with {@link EndUseController}. */
    static final String LISTINGS_SUMMARY =
            "The courier's bookings of scooters: their uses, or the active booking with active=true (courier)";

    /** The description of the listings of GET /api/v1/bookings, shared with {@link EndUseController}. */
    static final String LISTINGS_DESCRIPTION = "Two listings share this path; the filter selects one. "
            + "Without a filter (HE-39): the logged-in courier's own uses, the one in progress first, then the ended ones"
            + " from the most recent. Each use has its duration in whole minutes (counted up to now while it is in"
            + " progress), its distance in km to one decimal (BR10, HE-198; null while in progress) and the overtime"
            + " charged to the chain (BR7, 0 when there is none; null while in progress). The list is empty when the"
            + " courier has no uses. "
            + "With active=true (HE-34): the logged-in courier's active booking, a reservation or a use, so that the My"
            + " use page shows the use in progress and lets the courier end it: a list with at most one booking (BR4),"
            + " empty when there is none. HE-199: lowBattery is true once the battery of the use has reached the"
            + " low-battery alert level (BR8, 15 % by default); it is raised once per use and stays on. My use reads"
            + " this list again every 30 s.";

    /** The 200 of both listings: what each one answers, in the same words. */
    static final String LISTINGS_OK =
            "Without a filter: the courier's uses, the one in progress first, then the ended ones from the most recent."
                    + " With active=true: the courier's active booking, or an empty list when there is none.";

    private final CourierUsesQuery uses;

    public CourierUsesController(CourierUsesQuery uses) {
        this.uses = uses;
    }

    /**
     * The logged-in courier's own uses, in progress or ended (HE-39): the courier comes from the token, so
     * another courier's uses are never listed. Only the courier may read them (403 otherwise).
     *
     * @param courier the logged-in courier, whose name is the email of the account
     */
    @GetMapping
    @PreAuthorize("hasRole('COURIER')")
    @Operation(summary = LISTINGS_SUMMARY, description = LISTINGS_DESCRIPTION)
    @ApiResponse(responseCode = "200", description = LISTINGS_OK)
    @ApiResponse(responseCode = "403", description = "Not a courier")
    public List<CourierUseResponse> uses(Authentication courier) {
        return uses.usesOf(courier.getName()).stream()
                .map(CourierUseResponse::from)
                .toList();
    }
}
