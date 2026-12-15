package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import pt.ua.hipereats.application.port.out.UnacknowledgedUnlock;

/** A scooter whose unlock command got no acknowledgement after its last attempt (HE-63, BR12). */
public record UnacknowledgedUnlockResponse(
        @Schema(description = "Code of the scooter") String scooterCode,
        @Schema(description = "Id of the scooter's store") long storeId,
        @Schema(description = "Name of the scooter's store") String storeName,

        @Schema(description = "When the unacknowledged unlock command was first sent (ISO-8601)")
        Instant firstSentAt) {

    static UnacknowledgedUnlockResponse from(UnacknowledgedUnlock unlock) {
        return new UnacknowledgedUnlockResponse(
                unlock.scooterCode(), unlock.storeId(), unlock.storeName(), unlock.firstSentAt());
    }
}
