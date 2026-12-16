package pt.ua.hipereats.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.ua.hipereats.application.port.in.PublicFeedQuery;
import pt.ua.hipereats.application.port.in.PublicStation;
import pt.ua.hipereats.domain.fleet.RangeRule;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * The public GBFS v3.0 feed (HE-873, practice T9): five read-only files under {@code /gbfs}, open to everyone.
 * The stores are the stations and the scooters that can be reserved are the vehicles available. It has no
 * personal data and nothing about couriers or bookings: the scooters are counted, never listed. A contract test
 * validates every file against the official JSON schemas of MobilityData.
 */
@RestController
@RequestMapping(path = "/gbfs", produces = MediaType.APPLICATION_JSON_VALUE)
@SecurityRequirements
@Tag(name = "GBFS feed", description = "The public GBFS v3.0 feed of the stores and their available scooters")
public class PublicFeedController {

    private static final String VERSION = "3.0";
    private static final String LANGUAGE = "pt";

    /** How long a client may keep the files that change often (seconds). */
    private static final int LIVE_TTL = 60;

    /** How long a client may keep the files that almost never change (seconds). */
    private static final int STATIC_TTL = 3600;

    private final PublicFeedQuery feed;
    private final Clock clock;
    private final String contactEmail;
    private final Map<ScooterType, Integer> rangeMeters;

    public PublicFeedController(
            PublicFeedQuery feed,
            Clock clock,
            @Value("${hipereats.gbfs.feed-contact-email}") String contactEmail,
            RangeRule rangeRule) {
        this.feed = feed;
        this.clock = clock;
        this.contactEmail = contactEmail;
        // The range of a full battery, as configured for the range rule of the platform (BR1).
        this.rangeMeters = Map.of(
                ScooterType.STANDARD, meters(rangeRule.standardFullRangeKm()),
                ScooterType.LONG_RANGE, meters(rangeRule.longRangeFullRangeKm()));
    }

    /** Kilometres to metres, rounded only at the end, so that 25.5 km are 25500 m. */
    private static int meters(BigDecimal km) {
        return km.movePointRight(3).setScale(0, java.math.RoundingMode.HALF_UP).intValueExact();
    }

    @GetMapping("/gbfs.json")
    @Operation(
            summary = "The discovery file of the GBFS feed (public)",
            description = "HE-873: lists the other files of the GBFS v3.0 feed with their URLs. No token needed.")
    @ApiResponse(responseCode = "200", description = "The files of the feed")
    public Envelope<Feeds> discovery() {
        List<FeedLink> links = List.of(
                link("system_information"), link("vehicle_types"), link("station_information"), link("station_status"));
        return envelope(STATIC_TTL, new Feeds(links));
    }

    @GetMapping("/system_information.json")
    @Operation(
            summary = "The system information of the GBFS feed (public)",
            description = "HE-873: the name, language, time zone and contact of the platform. No token needed.")
    @ApiResponse(responseCode = "200", description = "The system information")
    public Envelope<SystemInformation> systemInformation() {
        return envelope(
                STATIC_TTL,
                new SystemInformation(
                        "hipereats",
                        List.of(LANGUAGE),
                        List.of(text("HiperEats")),
                        "Mo-Su 00:00-24:00",
                        contactEmail,
                        "Europe/Lisbon"));
    }

    @GetMapping("/vehicle_types.json")
    @Operation(
            summary = "The vehicle types of the GBFS feed (public)",
            description = "HE-873: the standard and the long-range electric scooters. No token needed.")
    @ApiResponse(responseCode = "200", description = "The vehicle types")
    public Envelope<VehicleTypes> vehicleTypes() {
        return envelope(
                STATIC_TTL,
                new VehicleTypes(List.of(vehicleType(ScooterType.STANDARD), vehicleType(ScooterType.LONG_RANGE))));
    }

    @GetMapping("/station_information.json")
    @Operation(
            summary = "The stations of the GBFS feed (public)",
            description = "HE-873: the stores that have a position, with their name, position and capacity."
                    + " No token needed.")
    @ApiResponse(responseCode = "200", description = "The stations")
    public Envelope<StationInformationData> stationInformation() {
        List<StationInformation> stations = feed.stations().stream()
                .map(station -> new StationInformation(
                        String.valueOf(station.storeId()),
                        List.of(text(station.name())),
                        station.position().latitude(),
                        station.position().longitude(),
                        station.capacity()))
                .toList();
        return envelope(STATIC_TTL, new StationInformationData(stations));
    }

    @GetMapping("/station_status.json")
    @Operation(
            summary = "The scooters available at each station of the GBFS feed (public)",
            description =
                    "HE-873: how many scooters of each type can be reserved at each store now, and when one of them last reported. A store none of whose scooters has reported is left out. No token needed.")
    @ApiResponse(responseCode = "200", description = "The status of the stations")
    public Envelope<StationStatusData> stationStatus() {
        // A station none of whose scooters has reported has no status to show yet.
        List<StationStatus> stations = feed.stations().stream()
                .filter(station -> station.lastReported() != null)
                .map(PublicFeedController::statusOf)
                .toList();
        return envelope(LIVE_TTL, new StationStatusData(stations));
    }

    private static StationStatus statusOf(PublicStation station) {
        List<TypeCount> byType = station.available().entrySet().stream()
                .map(entry -> new TypeCount(vehicleTypeId(entry.getKey()), entry.getValue()))
                .toList();
        return new StationStatus(
                String.valueOf(station.storeId()),
                station.availableTotal(),
                byType,
                station.disabled(),
                true,
                true,
                true,
                station.lastReported().toString());
    }

    private VehicleType vehicleType(ScooterType type) {
        return new VehicleType(vehicleTypeId(type), "scooter_standing", "electric", rangeMeters.get(type));
    }

    private static String vehicleTypeId(ScooterType type) {
        return type.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static LocalizedText text(String text) {
        return new LocalizedText(text, LANGUAGE);
    }

    private static FeedLink link(String name) {
        String url = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/gbfs/" + name + ".json")
                .toUriString();
        return new FeedLink(name, url);
    }

    private <T> Envelope<T> envelope(int ttl, T data) {
        return new Envelope<>(clock.instant().toString(), ttl, VERSION, data);
    }

    /** The wrapper that every file of the feed has. */
    record Envelope<T>(@JsonProperty("last_updated") String lastUpdated, int ttl, String version, T data) {}

    record Feeds(List<FeedLink> feeds) {}

    record FeedLink(String name, String url) {}

    record LocalizedText(String text, String language) {}

    record SystemInformation(
            @JsonProperty("system_id") String systemId,
            List<String> languages,
            List<LocalizedText> name,
            @JsonProperty("opening_hours") String openingHours,
            @JsonProperty("feed_contact_email") String feedContactEmail,
            String timezone) {}

    record VehicleTypes(@JsonProperty("vehicle_types") List<VehicleType> vehicleTypes) {}

    record VehicleType(
            @JsonProperty("vehicle_type_id") String vehicleTypeId,
            @JsonProperty("form_factor") String formFactor,
            @JsonProperty("propulsion_type") String propulsionType,
            @JsonProperty("max_range_meters") int maxRangeMeters) {}

    record StationInformationData(List<StationInformation> stations) {}

    record StationInformation(
            @JsonProperty("station_id") String stationId,
            List<LocalizedText> name,
            double lat,
            double lon,
            int capacity) {}

    record StationStatusData(List<StationStatus> stations) {}

    record StationStatus(
            @JsonProperty("station_id") String stationId,
            @JsonProperty("num_vehicles_available") int numVehiclesAvailable,
            @JsonProperty("vehicle_types_available") List<TypeCount> vehicleTypesAvailable,
            @JsonProperty("num_vehicles_disabled") int numVehiclesDisabled,
            @JsonProperty("is_installed") boolean isInstalled,
            @JsonProperty("is_renting") boolean isRenting,
            @JsonProperty("is_returning") boolean isReturning,
            @JsonProperty("last_reported") String lastReported) {}

    record TypeCount(@JsonProperty("vehicle_type_id") String vehicleTypeId, int count) {}
}
