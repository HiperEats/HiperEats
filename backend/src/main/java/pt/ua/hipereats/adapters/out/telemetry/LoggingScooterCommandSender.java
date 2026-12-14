package pt.ua.hipereats.adapters.out.telemetry;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.ScooterCommandSender;

/** With telemetry off ({@code hipereats.telemetry.enabled=false}) there is no broker: commands are only logged. */
@Component
@ConditionalOnProperty(name = "hipereats.telemetry.enabled", havingValue = "false")
class LoggingScooterCommandSender implements ScooterCommandSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingScooterCommandSender.class);

    @Override
    public void unlock(String scooterCode, String commandId, Instant sentAt) {
        log.warn("Telemetry is off: the unlock command {} to {} was not sent", commandId, scooterCode);
    }
}
