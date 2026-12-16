package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.hipereats.RulesConfiguration;
import pt.ua.hipereats.application.port.in.PublicFeedQuery;
import pt.ua.hipereats.application.port.out.RulesOfUseRepository;

/** The range of the public feed is the one of the range rule (BR1), which accepts decimal kilometres. */
class PublicFeedConfigurationTest {

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
            .withUserConfiguration(RulesConfiguration.class, PublicFeedController.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(RulesOfUseRepository.class, () -> mock(RulesOfUseRepository.class))
            .withBean(PublicFeedQuery.class, () -> mock(PublicFeedQuery.class))
            .withPropertyValues(
                    "hipereats.gbfs.feed-contact-email=feed@example.test",
                    "hipereats.rules.range.margin=1.2",
                    "hipereats.rules.low-battery.alert-level-percent=15",
                    "hipereats.rules.scooter-type.standard-max-km=3",
                    "hipereats.rules.delivery-radius-km=3",
                    "hipereats.rules.reservation.validity-minutes=15",
                    "hipereats.rules.unlock.ack-timeout-seconds=10",
                    "hipereats.rules.unlock.max-attempts=3");

    @Test
    @Requirement("HE-873")
    @DisplayName("BR1: a full range of 25.5 km starts the application and is 25500 m in the feed")
    void whenTheFullRangeHasDecimals_thenTheFeedStartsAndShowsItInMetres() {
        application
                .withPropertyValues(
                        "hipereats.rules.range.standard-full-km=25.5", "hipereats.rules.range.long-range-full-km=50.25")
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    var types = context.getBean(PublicFeedController.class)
                            .vehicleTypes()
                            .data()
                            .vehicleTypes();

                    assertThat(types)
                            .extracting(type -> type.vehicleTypeId() + "=" + type.maxRangeMeters())
                            .containsExactlyInAnyOrder("standard=25500", "long_range=50250");
                });
    }
}
