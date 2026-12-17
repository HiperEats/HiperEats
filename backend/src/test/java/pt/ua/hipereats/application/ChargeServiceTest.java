package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.ChargeListing;
import pt.ua.hipereats.application.port.out.ChargeAtStore;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;
import pt.ua.hipereats.domain.charge.ChargeType;

class ChargeServiceTest {

    @Test
    @Requirement("HE-206")
    void whenTheChargesAreListed_thenEachKeepsItsScooterAndItsStoreInTheOrderOfTheRepository() {
        ChargeRepository repository = mock(ChargeRepository.class);
        Charge newer = new Charge(
                2L,
                12L,
                ChargeType.OVERTIME,
                new BigDecimal("4.00"),
                ChargeStatus.PAID,
                "pi_2",
                Instant.parse("2026-12-14T10:00:00Z"));
        Charge older = new Charge(
                1L,
                11L,
                ChargeType.OVERTIME,
                new BigDecimal("2.00"),
                ChargeStatus.FAILED,
                null,
                Instant.parse("2026-12-13T10:00:00Z"));
        given(repository.findAllNewestFirst())
                .willReturn(List.of(
                        new ChargeAtStore(newer, "AV-01", "Aveiro"), new ChargeAtStore(older, "LE-07", "Leiria")));

        List<ChargeListing> listed = new ChargeService(repository).listCharges();

        assertThat(listed)
                .containsExactly(
                        new ChargeListing(newer, "AV-01", "Aveiro"), new ChargeListing(older, "LE-07", "Leiria"));
    }
}
