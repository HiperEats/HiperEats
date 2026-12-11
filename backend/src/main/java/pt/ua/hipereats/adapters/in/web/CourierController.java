package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.CourierShift;
import pt.ua.hipereats.application.port.in.CourierShiftQuery;
import pt.ua.hipereats.application.port.in.TodayShifts;
import pt.ua.hipereats.domain.shift.ShiftStatus;

/** What the logged-in courier sees about themselves (HE-214: their shifts). */
@RestController
@RequestMapping("/api/v1/couriers/me")
@Tag(name = "Couriers", description = "What the logged-in courier sees about themselves")
public class CourierController {

    private final CourierShiftQuery shifts;

    public CourierController(CourierShiftQuery shifts) {
        this.shifts = shifts;
    }

    /**
     * The courier's shifts of today, in Europe/Lisbon, each with its status, today's date and whether
     * the courier is on one now (BR3).
     * Shifts are loaded as data, so this resource is read-only (other methods: 405).
     *
     * @param courier the logged-in courier, whose name is the email of the account
     */
    @GetMapping("/shift")
    @PreAuthorize("hasRole('COURIER')")
    @Operation(
            summary = "Today's shifts of the logged-in courier and whether they are on one now",
            description =
                    "HE-214: the courier's shifts of today (Europe/Lisbon), each with its status, and whether the courier is on one now. A courier can book a scooter only during a shift (BR3), so the web UI shows it before the courier searches. Shifts are loaded as data: this resource is read-only.")
    @ApiResponse(responseCode = "200", description = "Today's shifts")
    @ApiResponse(responseCode = "403", description = "Not a courier")
    public TodayShiftsResponse myShift(Authentication courier) {
        return TodayShiftsResponse.from(shifts.todayFor(courier.getName()));
    }

    /** The answer of GET /api/v1/couriers/me/shift. */
    public record TodayShiftsResponse(LocalDate date, boolean onShift, List<ShiftResponse> shifts) {

        static TodayShiftsResponse from(TodayShifts today) {
            return new TodayShiftsResponse(
                    today.date(),
                    today.onShift(),
                    today.shifts().stream().map(ShiftResponse::from).toList());
        }
    }

    public record ShiftResponse(OffsetDateTime startsAt, OffsetDateTime endsAt, ShiftStatus status) {

        static ShiftResponse from(CourierShift shift) {
            return new ShiftResponse(shift.startsAt(), shift.endsAt(), shift.status());
        }
    }
}
