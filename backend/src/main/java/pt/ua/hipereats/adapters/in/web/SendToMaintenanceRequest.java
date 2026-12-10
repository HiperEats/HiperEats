package pt.ua.hipereats.adapters.in.web;

/**
 * Body of {@code POST /api/v1/maintenance-tickets}: the scooter to send to maintenance (HE-200).
 *
 * @param reason the problem, as the operator writes it
 */
public record SendToMaintenanceRequest(String scooterCode, String reason) {
    // HE-200: stub
}
