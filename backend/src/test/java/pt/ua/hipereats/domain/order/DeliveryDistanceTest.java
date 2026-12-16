package pt.ua.hipereats.domain.order;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.domain.fleet.GeoPosition;

/** The distance of a delivery order is computed by the platform, never sent by the courier (HE-215). */
@Requirement("HE-215")
class DeliveryDistanceTest {

    private static final GeoPosition AVEIRO = new GeoPosition(40.6405, -8.6538);

    @Test
    void whenTheAddressIsAtTheStore_thenTheDistanceIsZero() {
        assertThat(DeliveryDistance.kmBetween(AVEIRO, AVEIRO)).isEqualByComparingTo("0.00");
    }

    @Test
    void whenTheAddressIsNorthOfTheStore_thenTheDistanceIsInKmToTheHundredth() {
        // 0.027 degrees of latitude: 3.0022 km.
        GeoPosition address = new GeoPosition(40.6675, -8.6538);

        assertThat(DeliveryDistance.kmBetween(AVEIRO, address)).isEqualByComparingTo("3.00");
        assertThat(DeliveryDistance.kmBetween(AVEIRO, address).scale()).isEqualTo(2);
    }

    @Test
    void whenTheDistanceIsHalfAHundredthOrMore_thenItRoundsUp() {
        // 0.02705 degrees of latitude: 3.0078 km, read as 3.01 (refused by BR2, never as 3.00).
        GeoPosition address = new GeoPosition(40.66755, -8.6538);

        assertThat(DeliveryDistance.kmBetween(AVEIRO, address)).isEqualByComparingTo("3.01");
    }

    @Test
    void whenTheStoreAndTheAddressSwap_thenTheDistanceIsTheSame() {
        GeoPosition address = new GeoPosition(40.6500, -8.6400);

        assertThat(DeliveryDistance.kmBetween(address, AVEIRO))
                .isEqualByComparingTo(DeliveryDistance.kmBetween(AVEIRO, address));
    }
}
