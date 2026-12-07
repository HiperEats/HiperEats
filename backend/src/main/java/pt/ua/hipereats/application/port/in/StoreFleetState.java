package pt.ua.hipereats.application.port.in;

import java.util.List;
import java.util.Map;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * The fleet state of one store (HE-61).
 *
 * @param scootersByState how many scooters are in each state; every state except {@code RETIRED} is
 *                        present, with 0 when no scooter is in it
 * @param inMaintenance   the scooters in maintenance, by code
 * @param lowBattery      the scooters that are not retired and whose latest battery is at or below the
 *                        alert level (BR8), the emptiest first, then by code
 */
public record StoreFleetState(
        long storeId,
        String storeName,
        Map<ScooterState, Integer> scootersByState,
        List<FleetScooter> inMaintenance,
        List<FleetScooter> lowBattery) {}
