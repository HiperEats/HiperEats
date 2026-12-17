# Fleet simulator

Plays the hardware of every scooter (battery, GPS, lock, fault sensor) and talks to the platform
only through MQTT, so another simulator that follows the same contract can replace it.
Spring Boot 4 (no web server), Java 21, Eclipse Paho.

## What it does

- Creates 3 stores with 10 scooters each, 7 standard and 3 long range (BR13, BR14):
  `AV-01`…`AV-10` (Aveiro), `IL-01`…`IL-10` (Ílhavo), `AG-01`…`AG-10` (Águeda). In each store,
  `-01` to `-07` are standard and `-08` to `-10` long range.
- Every scooter starts parked and **locked** at its store and publishes one telemetry reading every 5 s.
- When the platform sends an **unlock** command (BR12), the scooter acknowledges it, unlocks and
  rides to a random delivery address and back at 20 km/h, spending 4 % (standard) or 2 % (long range)
  of battery per km. Back at its store it locks again (BR6).
- Delivery addresses follow the order distribution of the specification (60 % within 2 km, 35 %
  between 2 and 3 km, 5 % beyond 3 km), but a scooter only rides the ones the platform would accept
  for it: up to 2 km for a standard scooter (BR14), up to 3 km for a long-range one (BR2), and only
  if the round trip with the 20 % margin fits in its range (BR1).
- 2 % of the trips report a fault from the delivery address on (BR8).
- Generates the **delivery orders** of the stores (HE-215, specification 4.4): from 10:00 to 23:00,
  one per store every 3 min at peak (11:30-14:30 and 19:00-22:00, the peaks of BR9) and every 15 min
  off-peak, the first one as soon as the store opens. Each has a synthetic address and its position,
  drawn with the same distribution (60 % within 2 km, 35 % between 2 and 3 km, 5 % beyond 3 km). The
  courier books a scooter for one of them; the platform computes its distance from the store.

Parameters come from the Product Specification (4.3) and are in `src/main/resources/application.yml`.
Each can be overridden with an environment variable (`simulator.telemetry-interval` becomes
`SIMULATOR_TELEMETRYINTERVAL`). The seed is fixed, so every run gives the same fleet and trips.
Values are checked at startup: a wrong configuration stops the simulator with a clear message.

The list of stores is replaced as a whole. To change it by environment variables, give every field
of every store (`SIMULATOR_STORES_0_CODE`, `SIMULATOR_STORES_0_NAME`, `SIMULATOR_STORES_0_LATITUDE`, ...);
setting only `SIMULATOR_STORES_0_STANDARDSCOOTERS` is refused.

Assumptions not in the specification: initial battery between 20 % and 100 %; deliveries from
0.2 km; orders beyond the 3 km radius reach up to 3.5 km; a scooter that reports 0 % does not answer
an unlock. For now a parked scooter does not charge
and a fault stays until the simulator restarts; this must change before the maintenance stories
of iteration 3 (for example a service command, or charging while parked).

## MQTT contract

| Direction | Topic | QoS |
|---|---|---|
| simulator → platform | `hipereats/scooters/{scooterCode}/telemetry` | 0 |
| platform → simulator | `hipereats/scooters/{scooterCode}/commands` | 1 |
| simulator → platform | `hipereats/scooters/{scooterCode}/acks` | 1 |
| simulator → platform | `hipereats/orders` | 1 |

Telemetry (fields as in `AGENTS.md`):

```json
{"scooterCode":"AV-01","timestamp":"2026-11-25T19:40:05.123Z","batteryPercent":76,
 "latitude":40.6405,"longitude":-8.6538,"locked":true,"fault":null}
```

`timestamp` and `acknowledgedAt` always have 3 decimals (milliseconds), so readings less than 1 s apart
stay in order.
`batteryPercent` is an integer (rounded down); `fault` is `null`, `BRAKE_FAULT`, `MOTOR_FAULT` or `BATTERY_FAULT`.

Unlock command and its acknowledgement:

```json
{"commandId":"c0ffee-1","type":"UNLOCK","sentAt":"2026-11-25T19:40:00Z"}
{"commandId":"c0ffee-1","scooterCode":"AV-01","type":"UNLOCK","acknowledgedAt":"2026-11-25T19:40:00.250Z"}
```

`commandId` is required. A command without it, for an unknown scooter, of an unknown type or for a
parked scooter that reports 0 % gets no acknowledgement. The same `commandId` received twice by the same scooter is acknowledged again but
starts no second trip (QoS 1 may deliver twice); ids are tracked per scooter.

If the connection drops between the command and its acknowledgement, the acknowledgement is lost
(logged as a warning). The platform must then resend the command **with the same `commandId`**: the
scooter acknowledges it again without starting a second trip.

Delivery order (HE-215):

```json
{"orderId":"5f0c3a52-8d6e-4c1b-9a51-0d1f6c2b7e10","storeCode":"AV","deliveryAddress":"Rua Nova 12, Aveiro",
 "latitude":40.6495,"longitude":-8.6538,"createdAt":"2026-12-18T12:00:00.000Z"}
```

`storeCode` is the prefix of the store's scooter codes (`AV` for `AV-01`); the platform finds the store
by its scooter `{storeCode}-01` and drops an order of a store it does not know or that has no location.
There is no distance: the platform computes it from the store's location to `latitude` and
`longitude`, so a courier never types it. `orderId` is random (not seeded), so the platform stores an
order delivered twice once, and never mistakes an order of a new run for one of an earlier run. The
order generator has its own seeded generator, so its orders do not change the trips of the fleet.

The order generator is configured under `simulator.orders` (`SIMULATOR_ORDERS_ENABLED`,
`SIMULATOR_ORDERS_OPENINGHOURS`, `SIMULATOR_ORDERS_PEAKS`, `SIMULATOR_ORDERS_PEAKINTERVAL`,
`SIMULATOR_ORDERS_OFFPEAKINTERVAL`), so that load tests and demos can raise the rate.

## Run and test

```bash
./mvnw test      # unit tests
./mvnw verify    # + integration tests with Mosquitto in Testcontainers (needs Docker)
```

With the whole stack (`docker compose up --build` at the repository root), watch the messages and
unlock a scooter:

```bash
docker compose exec mosquitto mosquitto_sub -t 'hipereats/scooters/#' -t hipereats/orders -v
docker compose exec mosquitto mosquitto_pub -t hipereats/scooters/AV-01/commands \
  -m '{"commandId":"demo-1","type":"UNLOCK","sentAt":"2026-11-25T19:40:00Z"}'
```
