package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * A scooter on a list of the fleet state (HE-61).
 *
 * @param batteryPercent the battery of its latest telemetry reading, or null if it has not reported yet
 */
public record FleetScooter(String code, ScooterType type, ScooterState state, Integer batteryPercent) {
}
