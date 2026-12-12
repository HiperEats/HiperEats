package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.hipereats.domain.maintenance.SlaRule;
import pt.ua.hipereats.domain.maintenance.SlaWarningRule;

/** The values of the maintenance SLA come from configuration (AGENTS.md, section 4), not from constants. */
class MaintenanceRulesConfigurationTest {

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
            .withUserConfiguration(MaintenanceRulesConfiguration.class);

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the peaks and the deadlines are read from configuration, in Lisbon time")
    void whenTheSlaValuesAreConfigured_thenTheRuleUsesThem() {
        application
                .withPropertyValues(
                        "hipereats.rules.sla.peaks=12:00-13:00,20:00-21:00",
                        "hipereats.rules.sla.peak-hours=1",
                        "hipereats.rules.sla.off-peak-hours=4",
                        "hipereats.rules.sla.warning-minutes=10")
                .run(context -> {
                    SlaRule rule = context.getBean(SlaRule.class);

                    // In July Lisbon is one hour ahead of UTC: opened at 12:00, 13:00 and 19:59.
                    assertThat(rule.deadlineFor(Instant.parse("2026-07-15T11:00:00Z")))
                            .isEqualTo(Instant.parse("2026-07-15T12:00:00Z"));
                    assertThat(rule.deadlineFor(Instant.parse("2026-07-15T12:00:00Z")))
                            .isEqualTo(Instant.parse("2026-07-15T16:00:00Z"));
                    assertThat(rule.deadlineFor(Instant.parse("2026-07-15T18:59:00Z")))
                            .isEqualTo(Instant.parse("2026-07-15T20:00:00Z"));
                });
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: application.properties has the values of the Product Specification")
    void whenTheApplicationUsesItsOwnProperties_thenTheDeadlinesAreThoseOfTheSpecification() {
        application
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> {
                    SlaRule rule = context.getBean(SlaRule.class);

                    assertThat(rule.deadlineFor(Instant.parse("2026-12-09T11:30:00Z")))
                            .isEqualTo(Instant.parse("2026-12-09T13:30:00Z"));
                    assertThat(rule.deadlineFor(Instant.parse("2026-12-09T14:30:00Z")))
                            .isEqualTo(Instant.parse("2026-12-09T21:00:00Z"));
                    assertThat(rule.deadlineFor(Instant.parse("2026-12-09T22:00:00Z")))
                            .isEqualTo(Instant.parse("2026-12-10T06:00:00Z"));
                });
    }

    @Test
    @Requirement("HE-62")
    @DisplayName("BR16: the warning before the deadline is read from configuration")
    void whenTheWarningIsConfigured_thenTheRuleUsesIt() {
        application
                .withPropertyValues(
                        "hipereats.rules.sla.peaks=12:00-13:00",
                        "hipereats.rules.sla.peak-hours=1",
                        "hipereats.rules.sla.off-peak-hours=4",
                        "hipereats.rules.sla.warning-minutes=10")
                .run(context -> assertThat(context.getBean(SlaWarningRule.class))
                        .isEqualTo(new SlaWarningRule(Duration.ofMinutes(10))));
    }

    @Test
    @Requirement("HE-62")
    @DisplayName("BR16: application.properties has the 30 min of the Product Specification")
    void whenTheApplicationUsesItsOwnProperties_thenTheWarningIsThatOfTheSpecification() {
        application
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> assertThat(context.getBean(SlaWarningRule.class))
                        .isEqualTo(new SlaWarningRule(Duration.ofMinutes(30))));
    }

    @Test
    @Requirement("HE-200")
    void whenTheSlaIsNotConfigured_thenTheApplicationDoesNotStart() {
        application.run(context -> assertThat(context).getFailure().hasStackTraceContaining("hipereats.rules.sla."));
    }
}
