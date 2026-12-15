package pt.ua.hipereats.adapters.out.persistence;

/** A charge with the scooter and the store of its use, as the query of HE-206 reads them. */
record ChargeRow(ChargeEntity charge, String scooterCode, String storeName) {}
