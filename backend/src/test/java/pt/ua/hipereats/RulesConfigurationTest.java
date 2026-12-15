package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.hipereats.application.port.out.RulesOfUseRepository;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;
import pt.ua.hipereats.domain.fleet.UnlockRetryRule;

/**
 * The rule values come from configuration (AGENTS.md, section 4), not from constants. The placeholder
 * resolver is the application's own, so a missing value fails as it does at start-up.
 */
class RulesConfigurationTest {

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
            .withUserConfiguration(RulesConfiguration.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(RulesOfUseRepository.class, () -> mock(RulesOfUseRepository.class))
            .withPropertyValues(
                    "hipereats.rules.range.standard-full-km=25",
                    "hipereats.rules.range.long-range-full-km=50",
                    "hipereats.rules.range.margin=1.2",
                    "hipereats.rules.low-battery.alert-level-percent=15",
                    "hipereats.rules.delivery-radius-km=3",
                    "hipereats.rules.reservation.validity-minutes=15",
                    "hipereats.rules.unlock.ack-timeout-seconds=10",
                    "hipereats.rules.unlock.max-attempts=3");

    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: the limit of a standard scooter is read from hipereats.rules.scooter-type.standard-max-km")
    void whenStandardLimitIsConfiguredAt3Km_thenTheRuleUsesIt() {
        application
                .withPropertyValues("hipereats.rules.scooter-type.standard-max-km=3")
                .run(context -> {
                    ScooterTypeRule rule = context.getBean(ScooterTypeRule.class);

                    assertThat(rule.serves(ScooterType.STANDARD, new BigDecimal("3.00")))
                            .isTrue();
                    assertThat(rule.serves(ScooterType.STANDARD, new BigDecimal("3.01")))
                            .isFalse();
                });
    }

    @Test
    @Requirement("HE-31")
    void whenStandardLimitIsNotConfigured_thenApplicationDoesNotStart() {
        application.run(context -> assertThat(context)
                .getFailure()
                .hasStackTraceContaining("hipereats.rules.scooter-type.standard-max-km"));
    }

    @Test
    @Requirement("HE-61")
    @DisplayName("BR8: the low-battery alert level is read from hipereats.rules.low-battery.alert-level-percent")
    void whenAlertLevelIsConfiguredAt20Percent_thenTheRuleUsesIt() {
        application
                .withPropertyValues(
                        "hipereats.rules.scooter-type.standard-max-km=2",
                        "hipereats.rules.low-battery.alert-level-percent=20")
                .run(context -> {
                    LowBatteryRule rule = context.getBean(LowBatteryRule.class);

                    assertThat(rule.isLow(20)).isTrue();
                    assertThat(rule.isLow(21)).isFalse();
                });
    }

    @Test
    @Requirement("HE-61")
    void whenAlertLevelIsNotConfigured_thenApplicationDoesNotStart() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
                .withUserConfiguration(RulesConfiguration.class)
                .withBean(Clock.class, Clock::systemUTC)
                .withBean(RulesOfUseRepository.class, () -> mock(RulesOfUseRepository.class))
                .withPropertyValues(
                        "hipereats.rules.range.standard-full-km=25",
                        "hipereats.rules.range.long-range-full-km=50",
                        "hipereats.rules.range.margin=1.2",
                        "hipereats.rules.scooter-type.standard-max-km=2",
                        "hipereats.rules.delivery-radius-km=3",
                        "hipereats.rules.reservation.validity-minutes=15")
                .run(context -> assertThat(context)
                        .getFailure()
                        .hasStackTraceContaining("hipereats.rules.low-battery.alert-level-percent"));
    }

    @Test
    @Requirement("HE-32")
    @DisplayName("BR2: the delivery radius is read from hipereats.rules.delivery-radius-km")
    void whenDeliveryRadiusIsConfiguredAt4Km_thenTheRuleUsesIt() {
        application
                .withPropertyValues(
                        "hipereats.rules.scooter-type.standard-max-km=2", "hipereats.rules.delivery-radius-km=4")
                .run(context -> {
                    DeliveryRadiusRule rule = context.getBean(DeliveryRadiusRule.class);

                    assertThat(rule.covers(new BigDecimal("4.00"))).isTrue();
                    assertThat(rule.covers(new BigDecimal("4.01"))).isFalse();
                });
    }

    @Test
    @Requirement("HE-32")
    @DisplayName("BR5: the reservation validity is read from hipereats.rules.reservation.validity-minutes")
    void whenReservationValidityIsConfiguredAt10Minutes_thenTheRuleUsesIt() {
        application
                .withPropertyValues(
                        "hipereats.rules.scooter-type.standard-max-km=2",
                        "hipereats.rules.reservation.validity-minutes=10")
                .run(context -> {
                    ReservationRule rule = context.getBean(ReservationRule.class);
                    Instant reservedAt = Instant.parse("2026-12-07T19:00:00Z");

                    assertThat(rule.isValidAt(reservedAt, reservedAt.plus(Duration.ofMinutes(10))))
                            .isTrue();
                    assertThat(rule.isValidAt(
                                    reservedAt,
                                    reservedAt.plus(Duration.ofMinutes(10)).plusSeconds(1)))
                            .isFalse();
                });
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the wait for the acknowledgement and the attempts are read from hipereats.rules.unlock")
    void whenTheUnlockValuesAreConfigured_thenTheRetryRuleUsesThem() {
        application
                .withPropertyValues("hipereats.rules.scooter-type.standard-max-km=2")
                .run(context -> assertThat(context.getBean(UnlockRetryRule.class))
                        .isEqualTo(new UnlockRetryRule(Duration.ofSeconds(10), 3)));
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: without the number of attempts in configuration the application does not start")
    void whenTheUnlockAttemptsAreNotConfigured_thenApplicationDoesNotStart() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
                .withUserConfiguration(RulesConfiguration.class)
                .withBean(Clock.class, Clock::systemUTC)
                .withBean(RulesOfUseRepository.class, () -> mock(RulesOfUseRepository.class))
                .withPropertyValues("hipereats.rules.unlock.ack-timeout-seconds=10")
                .run(context -> assertThat(context).hasFailed());
    }
}
