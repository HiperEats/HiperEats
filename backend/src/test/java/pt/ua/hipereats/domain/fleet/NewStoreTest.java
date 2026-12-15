package pt.ua.hipereats.domain.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** A store the operator registers (HE-859): its name, address, location and fleet capacity. */
class NewStoreTest {

    private static final GeoPosition AVEIRO = new GeoPosition(40.6405, -8.6538);

    private static NewStore store(String name, String address, int capacity) {
        return new NewStore(name, address, AVEIRO, capacity);
    }

    @Test
    @Requirement("HE-859")
    void whenTheStoreIsValid_thenItKeepsItsNameAddressLocationAndCapacity() {
        NewStore store = store("Aveiro Glicínias", "Rua Dom Manuel Barbuda e Vasconcelos, Aveiro", 12);

        assertThat(store.name()).isEqualTo("Aveiro Glicínias");
        assertThat(store.address()).isEqualTo("Rua Dom Manuel Barbuda e Vasconcelos, Aveiro");
        assertThat(store.position()).isEqualTo(AVEIRO);
        assertThat(store.fleetCapacity()).isEqualTo(12);
    }

    @Test
    @Requirement("HE-859")
    void whenTheNameAndAddressHaveSpacesAround_thenTheyAreKeptWithoutThem() {
        NewStore store = store("  Aveiro Glicínias ", " Rua Direita 10 ", 12);

        assertThat(store.name()).isEqualTo("Aveiro Glicínias");
        assertThat(store.address()).isEqualTo("Rua Direita 10");
    }

    @Test
    @Requirement("HE-859")
    @DisplayName("BR13: a store with a fleet capacity of 1 can be registered")
    void whenTheFleetCapacityIsOne_thenTheStoreIsValid() {
        assertThat(store("Aveiro", "Rua Direita 10", 1).fleetCapacity()).isEqualTo(1);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @ValueSource(ints = {0, -1})
    @DisplayName("BR13: a store with a fleet capacity below 1 is refused")
    void whenTheFleetCapacityIsBelowOne_thenTheStoreIsRefused(int capacity) {
        assertThatThrownBy(() -> store("Aveiro", "Rua Direita 10", capacity))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void whenTheNameIsMissingOrBlank_thenTheStoreIsRefused(String name) {
        assertThatThrownBy(() -> store(name, "Rua Direita 10", 12)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void whenTheAddressIsMissingOrBlank_thenTheStoreIsRefused(String address) {
        assertThatThrownBy(() -> store("Aveiro", address, 12)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @ValueSource(strings = {"Ave\u0000iro", "Ave\niro", "Ave\tiro"})
    void whenTheNameHasAControlCharacter_thenTheStoreIsRefused(String name) {
        assertThatThrownBy(() -> store(name, "Rua Direita 10", 12)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @ValueSource(strings = {"Rua\u0000Direita 10", "Rua\nDireita 10"})
    void whenTheAddressHasAControlCharacter_thenTheStoreIsRefused(String address) {
        assertThatThrownBy(() -> store("Aveiro", address, 12)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-859")
    void whenTheLocationIsMissing_thenTheStoreIsRefused() {
        assertThatThrownBy(() -> new NewStore("Aveiro", "Rua Direita 10", null, 12))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @CsvSource({"90, 180", "-90, -180"})
    void whenTheLocationIsOnTheEdgeOfTheValidRange_thenTheStoreIsValid(double latitude, double longitude) {
        GeoPosition edge = new GeoPosition(latitude, longitude);

        assertThat(new NewStore("Aveiro Glicínias", "Rua Direita 10", edge, 12).position())
                .isEqualTo(edge);
    }

    @Test
    @Requirement("HE-859")
    void whenTheNameHasTheMaximumLength_thenTheStoreIsValid() {
        assertThat(store("a".repeat(100), "Rua Direita 10", 12).name()).hasSize(100);
    }

    @Test
    @Requirement("HE-859")
    void whenTheNameIsOneCharacterTooLong_thenTheStoreIsRefused() {
        assertThatThrownBy(() -> store("a".repeat(101), "Rua Direita 10", 12))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-859")
    void whenTheAddressHasTheMaximumLength_thenTheStoreIsValid() {
        assertThat(store("Aveiro", "a".repeat(200), 12).address()).hasSize(200);
    }

    @Test
    @Requirement("HE-859")
    void whenTheAddressIsOneCharacterTooLong_thenTheStoreIsRefused() {
        assertThatThrownBy(() -> store("Aveiro", "a".repeat(201), 12)).isInstanceOf(IllegalArgumentException.class);
    }
}
