package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The public GBFS v3.0 feed (HE-873, practice T9): every file is served without a token and is valid against
 * the official JSON schema of MobilityData (src/test/resources/gbfs/v3.0, from the gbfs-json-schema
 * repository). The stores are the stations and the available scooters are the vehicles available; the feed has
 * no personal data and nothing about couriers or bookings.
 */
@IntegrationTest
class GbfsFeedContractIT {

    private static final List<String> FILES =
            List.of("gbfs", "system_information", "vehicle_types", "station_information", "station_status");

    private static final SchemaRegistry SCHEMAS = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7);

    @Autowired
    private RestTestClient client;

    @Autowired
    private JsonMapper json;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TelemetryRepository telemetry;

    @Autowired
    private TestClock clock;

    @ParameterizedTest
    @ValueSource(strings = {"gbfs", "system_information", "vehicle_types", "station_information", "station_status"})
    @Requirement("HE-873")
    void whenAFileOfTheFeedIsRequestedWithoutToken_thenItIsValidAgainstTheOfficialSchema(String file) {
        long store = storeAt("Contract " + UUID.randomUUID(), 8, 40.6405, -8.6538);
        new FleetTestData(dataSource).addScooters(store, 2);
        String scooter = FleetTestData.uniqueCode();
        new FleetTestData(dataSource).addScooter(store, scooter, ScooterType.STANDARD, ScooterState.AVAILABLE);
        report(scooter, 80, Instant.now());

        JsonNode document = fetch(file);

        assertThat(errorsAgainstTheSchema(file, document)).isEmpty();
        assertThat(document.get("version").asString()).isEqualTo("3.0");
    }

    @Test
    @Requirement("HE-873")
    void whenTheSchemaIsGivenADocumentWithoutRequiredFields_thenItIsRefused() {
        // The contract test must be able to fail: an empty station status is not a valid one.
        JsonNode invalid = json.readTree("{\"data\": {\"stations\": [{\"station_id\": \"1\"}]}}");

        assertThat(errorsAgainstTheSchema("station_status", invalid)).isNotEmpty();
    }

    @Test
    @Requirement("HE-873")
    void whenTheDiscoveryFileIsRequested_thenItLinksTheOtherFilesOfTheFeed() {
        JsonNode feeds = fetch("gbfs").get("data").get("feeds");

        List<String> listed = StreamSupport.stream(feeds.spliterator(), false)
                .map(feed -> feed.get("name").asString())
                .toList();
        assertThat(listed)
                .containsExactlyInAnyOrder(
                        "system_information", "vehicle_types", "station_information", "station_status");
        feeds.forEach(feed -> {
            String url = feed.get("url").asString();
            assertThat(url).endsWith("/gbfs/" + feed.get("name").asString() + ".json");
            client.get().uri(url).exchange().expectStatus().isOk();
        });
    }

    @Test
    @Requirement("HE-873")
    void whenTheVehicleTypesAreRequested_thenTheStandardAndTheLongRangeScootersAreListed() {
        JsonNode types = fetch("vehicle_types").get("data").get("vehicle_types");

        List<String> ids = StreamSupport.stream(types.spliterator(), false)
                .map(type -> type.get("vehicle_type_id").asString())
                .toList();
        assertThat(ids).containsExactlyInAnyOrder("standard", "long_range");
        types.forEach(type -> assertThat(type.get("propulsion_type").asString()).isEqualTo("electric"));
    }

    @Test
    @Requirement("HE-873")
    void whenAStoreHasAPosition_thenItIsAStationWithItsCapacityAndTheScootersAvailable() {
        String name = "Station " + UUID.randomUUID();
        long store = storeAt(name, 10, 40.6405, -8.6538);
        FleetTestData fleet = new FleetTestData(dataSource);
        availableWithBattery(fleet, store, ScooterType.STANDARD, 80);
        availableWithBattery(fleet, store, ScooterType.STANDARD, 1);
        availableWithBattery(fleet, store, ScooterType.LONG_RANGE, 50);
        // Available, but BR1 refuses them for every delivery: no battery reading yet, and 0 %.
        fleet.addScooter(store, FleetTestData.uniqueCode(), ScooterType.STANDARD, ScooterState.AVAILABLE);
        availableWithBattery(fleet, store, ScooterType.LONG_RANGE, 0);
        fleet.addScooter(store, FleetTestData.uniqueCode(), ScooterType.STANDARD, ScooterState.RESERVED);
        fleet.addScooter(store, FleetTestData.uniqueCode(), ScooterType.STANDARD, ScooterState.IN_USE);
        fleet.addScooter(store, FleetTestData.uniqueCode(), ScooterType.STANDARD, ScooterState.MAINTENANCE);
        fleet.addScooter(store, FleetTestData.uniqueCode(), ScooterType.STANDARD, ScooterState.RETIRED);

        JsonNode station = stationOf("station_information", store);
        assertThat(station.get("name").get(0).get("text").asString()).isEqualTo(name);
        assertThat(station.get("lat").asDouble()).isEqualTo(40.6405);
        assertThat(station.get("lon").asDouble()).isEqualTo(-8.6538);
        assertThat(station.get("capacity").asInt()).isEqualTo(10);

        JsonNode status = stationOf("station_status", store);
        assertThat(status.get("num_vehicles_available").asInt()).isEqualTo(3);
        assertThat(status.get("num_vehicles_disabled").asInt()).isEqualTo(1);
        assertThat(status.get("is_renting").asBoolean()).isTrue();
        assertThat(status.get("is_returning").asBoolean()).isTrue();
        assertThat(status.get("is_installed").asBoolean()).isTrue();
        JsonNode byType = status.get("vehicle_types_available");
        assertThat(countOfType(byType, "standard")).isEqualTo(2);
        assertThat(countOfType(byType, "long_range")).isEqualTo(1);
    }

    @Test
    @Requirement("HE-873")
    void whenTheClockAdvancesWithoutANewReport_thenLastReportedStaysAtTheLastReport() {
        long store = storeAt("Report " + UUID.randomUUID(), 5, 40.64, -8.65);
        String scooter = FleetTestData.uniqueCode();
        new FleetTestData(dataSource).addScooter(store, scooter, ScooterType.STANDARD, ScooterState.AVAILABLE);
        Instant reported = clock.instant().minusSeconds(120).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        report(scooter, 70, reported);
        try {
            String before =
                    stationOf("station_status", store).get("last_reported").asString();
            clock.advance(Duration.ofHours(1));
            String after =
                    stationOf("station_status", store).get("last_reported").asString();

            assertThat(Instant.parse(before)).isEqualTo(reported);
            assertThat(Instant.parse(after)).isEqualTo(reported);
            assertThat(Instant.parse(fetch("station_status").get("last_updated").asString()))
                    .as("the file itself was generated an hour later")
                    .isAfter(reported.plus(Duration.ofMinutes(59)));
        } finally {
            clock.reset();
        }
    }

    @Test
    @Requirement("HE-873")
    void whenNoScooterOfAStationHasReported_thenTheStationHasNoStatusYet() {
        long store = storeAt("Silent " + UUID.randomUUID(), 5, 40.64, -8.65);
        new FleetTestData(dataSource)
                .addScooter(store, FleetTestData.uniqueCode(), ScooterType.STANDARD, ScooterState.AVAILABLE);

        assertThat(stationsOf("station_information"))
                .anyMatch(station -> station.get("station_id").asString().equals(String.valueOf(store)));
        assertThat(stationsOf("station_status"))
                .noneMatch(station -> station.get("station_id").asString().equals(String.valueOf(store)));
    }

    @Test
    @Requirement("HE-873")
    void whenAStoreHasNoPosition_thenItIsNotAStation() {
        long store = new FleetTestData(dataSource).createStore("No position " + UUID.randomUUID(), 5);

        assertThat(stationsOf("station_information"))
                .noneMatch(station -> station.get("station_id").asString().equals(String.valueOf(store)));
        assertThat(stationsOf("station_status"))
                .noneMatch(station -> station.get("station_id").asString().equals(String.valueOf(store)));
    }

    @Test
    @Requirement("HE-873")
    void whenTheFeedIsRead_thenItHasNoPersonalDataAndNothingAboutCouriersOrBookings() {
        long store = storeAt("Privacy " + UUID.randomUUID(), 5, 40.64, -8.65);
        String scooter = FleetTestData.uniqueCode();
        new FleetTestData(dataSource).addScooter(store, scooter, ScooterType.STANDARD, ScooterState.AVAILABLE);
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        accounts.create(email, Role.COURIER, store);

        for (String file : FILES) {
            String body = fetch(file).toString().toLowerCase();
            assertThat(body).as(file).doesNotContain(email.toLowerCase()).doesNotContain(scooter.toLowerCase());
            assertThat(body).as(file).doesNotContain("courier", "booking", "bearer");
        }
    }

    /** An available scooter that has reported this battery level now. */
    private void availableWithBattery(FleetTestData fleet, long store, ScooterType type, int battery) {
        String code = FleetTestData.uniqueCode();
        fleet.addScooter(store, code, type, ScooterState.AVAILABLE);
        report(code, battery, Instant.now());
    }

    private void report(String code, int battery, Instant at) {
        telemetry.saveLatest(new TelemetryReading(
                code, OffsetDateTime.ofInstant(at, ZoneOffset.UTC), battery, 40.64, -8.65, true, null));
    }

    private long storeAt(String name, int capacity, double latitude, double longitude) {
        long id = new FleetTestData(dataSource).createStore(name, capacity);
        jdbc.sql("UPDATE stores SET latitude = :lat, longitude = :lon WHERE id = :id")
                .param("lat", latitude)
                .param("lon", longitude)
                .param("id", id)
                .update();
        return id;
    }

    /** A file of the feed, requested without a token. */
    private JsonNode fetch(String file) {
        String body = client.get()
                .uri("/gbfs/{file}.json", file)
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentTypeCompatibleWith("application/json")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
        return json.readTree(body);
    }

    private List<JsonNode> stationsOf(String file) {
        return StreamSupport.stream(fetch(file).get("data").get("stations").spliterator(), false)
                .toList();
    }

    private JsonNode stationOf(String file, long store) {
        return stationsOf(file).stream()
                .filter(station -> station.get("station_id").asString().equals(String.valueOf(store)))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Store " + store + " is not a station in " + file));
    }

    private static int countOfType(JsonNode byType, String type) {
        return StreamSupport.stream(byType.spliterator(), false)
                .filter(entry -> entry.get("vehicle_type_id").asString().equals(type))
                .findFirst()
                .map(entry -> entry.get("count").asInt())
                .orElse(0);
    }

    private List<Error> errorsAgainstTheSchema(String file, JsonNode document) {
        try (InputStream schemaFile = getClass().getResourceAsStream("/gbfs/v3.0/" + file + ".json")) {
            Schema schema = SCHEMAS.getSchema(schemaFile);
            return schema.validate(document);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
