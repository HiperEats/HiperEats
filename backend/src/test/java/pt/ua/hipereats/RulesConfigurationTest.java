package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;

/**
 * The rule values come from configuration (AGENTS.md, section 4), not from constants. The placeholder
 * resolver is the application's own, so a missing value fails as it does at start-up.
 */
class RulesConfigurationTest {

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
            .withUserConfiguration(RulesConfiguration.class)
            .withPropertyValues(
                    "hipereats.rules.range.standard-full-km=25",
                    "hipereats.rules.range.long-range-full-km=50",
                    "hipereats.rules.range.margin=1.2",
                    "hipereats.rules.low-battery.alert-level-percent=15");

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
                .withPropertyValues(
                        "hipereats.rules.range.standard-full-km=25",
                        "hipereats.rules.range.long-range-full-km=50",
                        "hipereats.rules.range.margin=1.2",
                        "hipereats.rules.scooter-type.standard-max-km=2")
                .run(context -> assertThat(context)
                        .getFailure()
                        .hasStackTraceContaining("hipereats.rules.low-battery.alert-level-percent"));
    }
}
