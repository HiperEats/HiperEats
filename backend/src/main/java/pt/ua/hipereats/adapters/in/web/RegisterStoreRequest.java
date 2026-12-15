package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.NewStore;

/**
 * Body of {@code POST /api/v1/stores} (HE-859). An invalid body is refused while it is read, with
 * {@code 400 Bad Request}.
 */
public record RegisterStoreRequest(
        @Schema(
                description = "The name of the store: 1 to 100 characters, not blank, unique whatever the"
                        + " case; the spaces around it are removed",
                example = "Aveiro Glicínias",
                maxLength = NewStore.MAX_NAME_LENGTH,
                requiredMode = Schema.RequiredMode.REQUIRED)
        String name,

        @Schema(
                description = "The postal address of the store: 1 to 200 characters, not blank",
                example = "Rua Direita 10, Aveiro",
                maxLength = NewStore.MAX_ADDRESS_LENGTH,
                requiredMode = Schema.RequiredMode.REQUIRED)
        String address,

        @Schema(
                description = "Latitude of the store, in decimal degrees (WGS 84), from -90 to 90: the centre of"
                        + " its parking area (BR12) and of its delivery radius (BR2)",
                example = "40.6405",
                minimum = "-90",
                maximum = "90",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Double latitude,

        @Schema(
                description = "Longitude of the store, in decimal degrees (WGS 84), from -180 to 180",
                example = "-8.6538",
                minimum = "-180",
                maximum = "180",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Double longitude,

        @Schema(
                description = "The most scooters the store may hold (BR13): a whole number, at least 1",
                type = "integer",
                format = "int32",
                example = "12",
                minimum = "1",
                requiredMode = Schema.RequiredMode.REQUIRED)
        // Read as a number of any kind, so that a decimal one is refused here instead of cut to a whole
        // one. Only this field refuses decimals, and the other endpoints keep Jackson's defaults. Like in
        // every endpoint, a string of digits ("12") is still read as the number (HE-859).
        Double fleetCapacity) {

    public RegisterStoreRequest {
        if (latitude == null || longitude == null) {
            throw new IllegalArgumentException("latitude and longitude are required");
        }
        if (fleetCapacity == null) {
            throw new IllegalArgumentException("fleetCapacity is required");
        }
        if (fleetCapacity % 1 != 0 || fleetCapacity < Integer.MIN_VALUE || fleetCapacity > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("fleetCapacity is a whole number");
        }
        // Checks the rest of the store now, so that an invalid one is refused with 400 as it is read.
        toStore(name, address, latitude, longitude, fleetCapacity.intValue());
    }

    private static NewStore toStore(String name, String address, double latitude, double longitude, int capacity) {
        return new NewStore(name, address, new GeoPosition(latitude, longitude), capacity);
    }

    NewStore toStore() {
        return toStore(name, address, latitude, longitude, fleetCapacity.intValue());
    }
}
