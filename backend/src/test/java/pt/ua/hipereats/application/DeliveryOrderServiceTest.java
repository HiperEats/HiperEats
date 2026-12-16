package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.NewDeliveryOrder;
import pt.ua.hipereats.application.port.in.RecordDeliveryOrderUseCase.Result;
import pt.ua.hipereats.application.port.out.StoreLocation;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/** The delivery orders of the order generator and the open ones a courier sees (HE-215). */
@Requirement("HE-215")
class DeliveryOrderServiceTest {

    private static final long AVEIRO = 10L;
    private static final long ILHAVO = 20L;
    private static final GeoPosition AVEIRO_STORE = new GeoPosition(40.6405, -8.6538);
    private static final Instant NOW = Instant.parse("2026-12-18T12:00:00Z");
    private static final String RITA = "rita@example.test";

    private final InMemoryDeliveryOrders orders = new InMemoryDeliveryOrders();
    private final Map<String, UserAccount> accounts = new HashMap<>();
    private final DeliveryOrderService service;

    DeliveryOrderServiceTest() {
        orders.locateStore("AV", new StoreLocation(AVEIRO, "Aveiro", AVEIRO_STORE));
        accounts.put(RITA, new UserAccount(1L, RITA, "Rita", Role.COURIER, AVEIRO, true, null));
        UserAccountRepository accountRepository = mock(UserAccountRepository.class);
        when(accountRepository.findByEmail(anyString()))
                .thenAnswer(call -> Optional.ofNullable(accounts.get((String) call.getArgument(0))));
        service = new DeliveryOrderService(
                orders, accountRepository, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(60));
    }

    private static NewDeliveryOrder order(String id, String storeCode, GeoPosition position) {
        return new NewDeliveryOrder(id, storeCode, "Rua Direita 10, Aveiro", position, NOW.minusSeconds(60));
    }

    @Test
    void whenAnOrderArrives_thenItIsStoredWithTheDistanceFromItsStore() {
        // 0.009 degrees of latitude north of the store: 1.0007 km.
        Result result = service.record(order("ord-1", "AV", new GeoPosition(40.6495, -8.6538)));

        assertThat(result).isEqualTo(Result.RECORDED);
        DeliveryOrder stored = orders.byExternalId("ord-1").orElseThrow();
        assertThat(stored.storeId()).isEqualTo(AVEIRO);
        assertThat(stored.deliveryAddress()).isEqualTo("Rua Direita 10, Aveiro");
        assertThat(stored.distanceKm()).isEqualByComparingTo("1.00");
        assertThat(stored.createdAt()).isEqualTo(NOW.minusSeconds(60));
    }

    @Test
    void whenTheSameOrderArrivesTwice_thenItIsStoredOnce() {
        service.record(order("ord-1", "AV", AVEIRO_STORE));

        assertThat(service.record(order("ord-1", "AV", AVEIRO_STORE))).isEqualTo(Result.IGNORED_DUPLICATE);
        assertThat(orders.findOpen(AVEIRO, Instant.EPOCH)).hasSize(1);
    }

    @Test
    void whenTheStoreIsUnknownOrHasNoLocation_thenTheOrderIsDropped() {
        assertThat(service.record(order("ord-1", "XX", AVEIRO_STORE))).isEqualTo(Result.IGNORED_UNKNOWN_STORE);
        assertThat(orders.byExternalId("ord-1")).isEmpty();
    }

    @Test
    void whenTheAddressIsFartherThanABookingCanStore_thenTheOrderIsDropped() {
        assertThat(service.record(order("ord-1", "AV", new GeoPosition(-40.0, 120.0))))
                .isEqualTo(Result.IGNORED_TOO_FAR);
        assertThat(orders.byExternalId("ord-1")).isEmpty();
    }

    @Test
    void whenTheCourierAsksForOpenOrders_thenTheyAreTheOpenOnesOfTheirStoreFromTheLastHour() {
        Instant aMinuteAgo = NOW.minusSeconds(60);
        long recent = orders.add(AVEIRO, "Rua A", "1", aMinuteAgo);
        long taken = orders.add(AVEIRO, "Rua B", "1", aMinuteAgo);
        orders.assign(taken, 7L);
        orders.add(ILHAVO, "Rua C", "1", aMinuteAgo);
        orders.add(AVEIRO, "Rua D", "1", NOW.minusSeconds(3601));
        long edge = orders.add(AVEIRO, "Rua E", "1", NOW.minusSeconds(3600));

        assertThat(service.openOrdersFor(RITA)).extracting(DeliveryOrder::id).containsExactlyInAnyOrder(recent, edge);
    }

    @Test
    void whenTheCourierHasNoAccountOrNoStore_thenThereAreNoOpenOrders() {
        accounts.put(
                "nostore@example.test",
                new UserAccount(2L, "nostore@example.test", "N", Role.COURIER, null, true, null));
        orders.add(AVEIRO, "Rua A", "1", NOW);

        assertThat(service.openOrdersFor("nostore@example.test")).isEmpty();
        assertThat(service.openOrdersFor("unknown@example.test")).isEmpty();
    }
}
