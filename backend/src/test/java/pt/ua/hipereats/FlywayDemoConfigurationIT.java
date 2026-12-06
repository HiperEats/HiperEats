package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;

/**
 * How Spring Boot passes the demo data settings to Flyway (HE-214): the placeholder of the first day
 * keeps its name, and the tests' locations leave the demo data out (Docker Compose adds it).
 */
@IntegrationTest
class FlywayDemoConfigurationIT {

    @Autowired
    private FlywayProperties flyway;

    @Test
    @Requirement("HE-214")
    void whenTheApplicationStarts_thenFlywayHasTheFirstDayOfTheDemoShifts() {
        assertThat(flyway.getPlaceholders())
                .containsEntry("demoFirstDay", "(now() AT TIME ZONE 'Europe/Lisbon')::date");
    }

    @Test
    @Requirement("HE-214")
    void whenTheTestsRun_thenTheDemoDataIsNotLoaded() {
        assertThat(flyway.getLocations()).containsExactly("classpath:db/migration");
    }
}
