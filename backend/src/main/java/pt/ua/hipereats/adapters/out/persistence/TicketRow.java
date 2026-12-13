package pt.ua.hipereats.adapters.out.persistence;

/** A ticket with the name of its store and of its technician, as the query of HE-62 reads them. */
record TicketRow(MaintenanceTicketEntity ticket, String storeName, String technicianName) {}
