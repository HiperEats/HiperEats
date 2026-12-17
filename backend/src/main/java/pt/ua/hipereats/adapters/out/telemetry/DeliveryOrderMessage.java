package pt.ua.hipereats.adapters.out.telemetry;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.OffsetDateTime;
import java.util.regex.Pattern;
import pt.ua.hipereats.application.port.in.NewDeliveryOrder;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * A delivery order of the order generator, as it arrives on {@code hipereats/orders} (HE-215,
 * simulator/README.md): {@code orderId}, {@code storeCode}, {@code deliveryAddress}, {@code latitude},
 * {@code longitude} and {@code createdAt}. It has no distance: the platform computes it.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DeliveryOrderMessage(
        String orderId, String storeCode, String deliveryAddress, Double latitude, Double longitude, String createdAt) {

    private static final int MAX_ORDER_ID_LENGTH = 64;
    private static final int MAX_ADDRESS_LENGTH = 200;
    /** The prefix of the store's scooter codes, such as "AV" for "AV-01". */
    private static final Pattern STORE_CODE = Pattern.compile("[A-Z0-9]{1,16}");

    private static final JsonMapper STRICT_JSON = JsonMapper.builder()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    /**
     * Reads one MQTT payload.
     *
     * @throws tools.jackson.core.JacksonException if it is not valid JSON or a field has the wrong type
     */
    static DeliveryOrderMessage parse(byte[] payload) {
        return STRICT_JSON.readValue(payload, DeliveryOrderMessage.class);
    }

    /**
     * The order, checked.
     *
     * @throws IllegalArgumentException if a field is missing or invalid
     * @throws java.time.format.DateTimeParseException if createdAt is not ISO-8601 with an offset
     */
    NewDeliveryOrder toOrder() {
        if (orderId == null || orderId.isBlank() || orderId.length() > MAX_ORDER_ID_LENGTH) {
            throw new IllegalArgumentException("orderId is required, up to " + MAX_ORDER_ID_LENGTH + " characters");
        }
        if (storeCode == null || !STORE_CODE.matcher(storeCode).matches()) {
            throw new IllegalArgumentException("storeCode is required: capital letters and digits");
        }
        if (deliveryAddress == null
                || deliveryAddress.isBlank()
                || deliveryAddress.strip().length() > MAX_ADDRESS_LENGTH) {
            throw new IllegalArgumentException(
                    "deliveryAddress is required, up to " + MAX_ADDRESS_LENGTH + " characters");
        }
        if (latitude == null || longitude == null || createdAt == null) {
            throw new IllegalArgumentException("latitude, longitude and createdAt are required");
        }
        return new NewDeliveryOrder(
                orderId,
                storeCode,
                deliveryAddress.strip(),
                new GeoPosition(latitude, longitude),
                OffsetDateTime.parse(createdAt).toInstant());
    }
}
