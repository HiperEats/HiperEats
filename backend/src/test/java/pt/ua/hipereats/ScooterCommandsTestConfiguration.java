package pt.ua.hipereats;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Records the commands to the scooters in the tests that start the whole application (HE-32). */
@TestConfiguration(proxyBeanMethods = false)
public class ScooterCommandsTestConfiguration {

    @Bean
    @Primary
    RecordingScooterCommandSender recordingScooterCommandSender() {
        return new RecordingScooterCommandSender();
    }
}
