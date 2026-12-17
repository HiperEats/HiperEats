package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.CourierUse;
import pt.ua.hipereats.application.port.in.CourierUsesQuery;
import pt.ua.hipereats.application.port.out.CourierUseRepository;
import pt.ua.hipereats.application.port.out.UseAtStore;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;

/**
 * The courier dashboard (HE-39): the logged-in courier's own uses, the one in progress first, then the
 * ended ones from the most recent. An ended use shows its duration, its distance to one decimal (BR10) and
 * the overtime charged to the chain (BR7). A use in progress counts its duration up to now and shows no
 * distance or overtime until it ends.
 */
@Service
public class CourierUsesService implements CourierUsesQuery {

    /** In progress first; then the most recent start first; of the same start, the most recent booking. */
    private static final Comparator<UseAtStore> IN_PROGRESS_FIRST_THEN_NEWEST_FIRST = Comparator.comparing(
                    (UseAtStore stored) -> stored.use().status() != BookingStatus.IN_USE)
            .thenComparing(stored -> stored.use().startedAt(), Comparator.reverseOrder())
            .thenComparing(stored -> stored.use().id(), Comparator.reverseOrder());

    private final UserAccountRepository accounts;
    private final CourierUseRepository uses;
    private final Clock clock;

    public CourierUsesService(UserAccountRepository accounts, CourierUseRepository uses, Clock clock) {
        this.accounts = accounts;
        this.uses = uses;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CourierUse> usesOf(String courierEmail) {
        Instant now = clock.instant();
        return accounts
                .findByEmail(UserAccount.normalizeEmail(courierEmail))
                .map(courier -> uses.findUsesOf(courier.id()))
                .orElse(List.of())
                .stream()
                .sorted(IN_PROGRESS_FIRST_THEN_NEWEST_FIRST)
                .map(stored -> toCourierUse(stored, now))
                .toList();
    }

    private static CourierUse toCourierUse(UseAtStore stored, Instant now) {
        Booking use = stored.use();
        return switch (use.status()) {
            case IN_USE ->
                new CourierUse(
                        use.id(),
                        use.scooterCode(),
                        stored.storeName(),
                        use.startedAt(),
                        null,
                        CourierUse.State.IN_PROGRESS,
                        minutesBetween(use.startedAt(), now),
                        null,
                        null);
            case ENDED ->
                new CourierUse(
                        use.id(),
                        use.scooterCode(),
                        stored.storeName(),
                        use.startedAt(),
                        use.endedAt(),
                        CourierUse.State.ENDED,
                        minutesBetween(use.startedAt(), use.endedAt()),
                        stored.distanceKm().setScale(1, RoundingMode.HALF_UP),
                        overtimeOf(use));
            default -> throw new IllegalStateException("Booking " + use.id() + " is " + use.status() + ", not a use");
        };
    }

    private static long minutesBetween(Instant from, Instant to) {
        return Duration.between(from, to).toMinutes();
    }

    /**
     * The overtime the end of the use charged to the chain (BR7). Ending a use always records it, so a
     * missing one is read as none.
     */
    private static BigDecimal overtimeOf(Booking use) {
        return use.overtimeCharge() == null ? BigDecimal.ZERO.setScale(2) : use.overtimeCharge();
    }
}
