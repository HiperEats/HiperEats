package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.hipereats.domain.booking.OvertimeRule;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.ParkingAreaRule;
import pt.ua.hipereats.domain.fleet.Positions;

/** The values of ending a use come from configuration (AGENTS.md, section 4), not from constants. */
class EndUseRulesConfigurationTest {

    private static final GeoPosition STORE = new GeoPosition(40.6405, -8.6538);

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
            .withUserConfiguration(EndUseRulesConfiguration.class)
            .withPropertyValues(
                    "hipereats.rules.parking-area.radius-m=50",
                    "hipereats.rules.use.max-minutes=240",
                    "hipereats.rules.overtime.grace-minutes=15",
                    "hipereats.rules.overtime.period-minutes=15",
                    "hipereats.rules.overtime.fee-per-period-eur=2.00");

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: the radius of the parking area is read from hipereats.rules.parking-area.radius-m")
    void whenTheRadiusIsConfiguredAt80Metres_thenTheRuleUsesIt() {
        application
                .withPropertyValues("hipereats.rules.parking-area.radius-m=80")
                .run(context -> {
                    ParkingAreaRule rule = context.getBean(ParkingAreaRule.class);

                    assertThat(rule.contains(STORE, Positions.north(STORE, 80))).isTrue();
                    assertThat(rule.contains(STORE, Positions.north(STORE, 81))).isFalse();
                });
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR7: the maximum use, grace, period and fee are read from configuration")
    void whenTheOvertimeValuesAreConfigured_thenTheRuleUsesThem() {
        application
                .withPropertyValues(
                        "hipereats.rules.use.max-minutes=120",
                        "hipereats.rules.overtime.grace-minutes=10",
                        "hipereats.rules.overtime.period-minutes=30",
                        "hipereats.rules.overtime.fee-per-period-eur=3.50")
                .run(context -> {
                    OvertimeRule rule = context.getBean(OvertimeRule.class);

                    assertThat(rule.maxUse()).isEqualTo(Duration.ofMinutes(120));
                    assertThat(rule.charge(Duration.ofMinutes(10))).isEqualByComparingTo("0.00");
                    assertThat(rule.charge(Duration.ofMinutes(41))).isEqualByComparingTo("7.00");
                });
    }

    @Test
    @Requirement("HE-34")
    void whenTheFeeIsNotConfigured_thenTheApplicationDoesNotStart() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
                .withUserConfiguration(EndUseRulesConfiguration.class)
                .withPropertyValues("hipereats.rules.parking-area.radius-m=50")
                .run(context -> assertThat(context).getFailure().hasStackTraceContaining("hipereats.rules."));
    }
}
