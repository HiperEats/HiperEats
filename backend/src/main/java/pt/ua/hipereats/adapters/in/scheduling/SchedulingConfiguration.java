package pt.ua.hipereats.adapters.in.scheduling;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on the scheduled jobs of the platform, such as the expiry of reservations (HE-33). */
@Configuration
@EnableScheduling
class SchedulingConfiguration {}
