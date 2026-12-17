package pt.ua.hipereats.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** The operator finds a scooter by its code whatever the case of what they type (HE-1465). */
@IntegrationTest
class ScooterLookupIT {

    @Autowired
    private ScooterRepository scooters;

    @Autowired
    private DataSource dataSource;

    private FleetTestData data;
    private long storeId;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        storeId = data.createStore(10);
    }

    @Test
    void whenCodeIsTypedInAnotherCase_thenTheScooterIsFoundWithItsStoredCode() {
        String stored = "AV-" + FleetTestData.uniqueCode();
        data.addScooter(storeId, stored, ScooterType.STANDARD, ScooterState.AVAILABLE);

        assertThat(scooters.findByCode(stored.toLowerCase()))
                .get()
                .extracting(Scooter::code)
                .isEqualTo(stored);
    }

    @Test
    void whenTwoCodesDifferOnlyInCase_thenTheExactOneIsFound() {
        String upper = "ZX-" + FleetTestData.uniqueCode().toUpperCase();
        String lower = upper.toLowerCase();
        data.addScooter(storeId, upper, ScooterType.STANDARD, ScooterState.AVAILABLE);
        data.addScooter(storeId, lower, ScooterType.STANDARD, ScooterState.AVAILABLE);

        assertThat(scooters.findByCode(lower)).get().extracting(Scooter::code).isEqualTo(lower);
        assertThat(scooters.findByCode(upper)).get().extracting(Scooter::code).isEqualTo(upper);
    }

    @Test
    void whenNoScooterHasTheCodeInAnyCase_thenNothingIsFound() {
        assertThat(scooters.findByCode(FleetTestData.uniqueCode())).isEmpty();
    }
}
