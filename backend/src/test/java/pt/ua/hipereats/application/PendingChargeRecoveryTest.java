package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.ChargeAtStore;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;

/**
 * A charge is stored PENDING in the same transaction as the end of its use, and paid after it (HE-204).
 * A stop between the two leaves it PENDING for ever: at start-up, nothing is being paid any more, so
 * those charges are FAILED, and the chain's staff can follow them up.
 */
class PendingChargeRecoveryTest {

    private static final Instant AT = Instant.parse("2026-12-10T19:40:00Z");

    private final Map<Long, Charge> charges = new HashMap<>();

    @Test
    @Requirement("HE-204")
    @DisplayName("Start-up: a charge left PENDING by a stop is FAILED, and a charge already paid is left as it is")
    void whenTheApplicationStartsWithAPendingCharge_thenItIsFailedAndAPaidOneIsKept() {
        charges.put(1L, Charge.overtime(7L, new BigDecimal("2.00"), AT).withId(1L));
        charges.put(
                2L, Charge.overtime(8L, new BigDecimal("4.00"), AT).withId(2L).paid("pi_test_2"));

        int failed = recovery().failPendingCharges();

        assertThat(failed).isEqualTo(1);
        assertThat(charges.get(1L).status()).isEqualTo(ChargeStatus.FAILED);
        assertThat(charges.get(2L).status()).isEqualTo(ChargeStatus.PAID);
    }

    @Test
    @Requirement("HE-204")
    @DisplayName("Start-up: with no PENDING charge, nothing is failed")
    void whenTheApplicationStartsWithNoPendingCharge_thenNothingIsFailed() {
        charges.put(
                1L, Charge.overtime(7L, new BigDecimal("2.00"), AT).withId(1L).failed());

        int failed = recovery().failPendingCharges();

        assertThat(failed).isZero();
        assertThat(charges.get(1L).status()).isEqualTo(ChargeStatus.FAILED);
    }

    private PendingChargeRecovery recovery() {
        ChargeRepository repository = new ChargeRepository() {
            @Override
            public Charge save(Charge charge) {
                charges.put(charge.id(), charge);
                return charge;
            }

            @Override
            public List<ChargeAtStore> findAllNewestFirst() {
                return charges.values().stream()
                        .map(charge -> new ChargeAtStore(charge, "AV-01", "Aveiro"))
                        .toList();
            }

            @Override
            public List<Charge> findAllPending() {
                return charges.values().stream()
                        .filter(charge -> charge.status() == ChargeStatus.PENDING)
                        .toList();
            }
        };
        return new PendingChargeRecovery(repository);
    }
}
