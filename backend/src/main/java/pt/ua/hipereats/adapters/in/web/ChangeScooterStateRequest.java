package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Body of {@code PATCH /api/v1/scooters/{code}}: the state the operator wants the scooter in. A body
 * without a state, or with an unknown one, is refused while it is read, with {@code 400 Bad Request}.
 */
public record ChangeScooterStateRequest(
        @Schema(
                description = "The new state: AVAILABLE activates, INACTIVE deactivates, RETIRED retires;"
                        + " the other states are refused with 400",
                allowableValues = {"AVAILABLE", "INACTIVE", "RETIRED"},
                requiredMode = Schema.RequiredMode.REQUIRED)
        ScooterState state) {

    public ChangeScooterStateRequest {
        if (state == null) {
            throw new IllegalArgumentException("state is required");
        }
    }
}
