package pt.ua.hipereats.adapters.out.persistence;

import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * A ticket with the name of its store and of its technician, and the type of its scooter, as the query of HE-62
 * reads them.
 */
record TicketRow(MaintenanceTicketEntity ticket, String storeName, String technicianName, ScooterType scooterType) {}
