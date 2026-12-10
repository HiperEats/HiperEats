package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A row of {@code stores}, with only the columns the fleet needs. */
@Entity
@Table(name = "stores")
class StoreEntity {

    @Id
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "fleet_capacity", nullable = false)
    private int fleetCapacity;

    /** Centre of the parking area (BR12, HE-34); null, with the longitude, for a store not placed yet. */
    private Double latitude;

    private Double longitude;

    protected StoreEntity() {
        // for JPA
    }

    Long getId() {
        return id;
    }

    String getName() {
        return name;
    }

    int getFleetCapacity() {
        return fleetCapacity;
    }

    Double getLatitude() {
        return latitude;
    }

    Double getLongitude() {
        return longitude;
    }
}
