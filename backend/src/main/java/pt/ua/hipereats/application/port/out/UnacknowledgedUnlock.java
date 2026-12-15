package pt.ua.hipereats.application.port.out;

import java.time.Instant;

/**
 * A scooter whose unlock command got no acknowledgement after its last attempt (HE-63, BR12).
 *
 * @param firstSentAt when that command was first sent
 */
public record UnacknowledgedUnlock(String scooterCode, long storeId, String storeName, Instant firstSentAt) {}
