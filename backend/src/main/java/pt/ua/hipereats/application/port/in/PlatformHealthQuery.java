package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.application.PlatformHealth;

/** Inbound port: the health of the platform components and the accounts of each role, for the admin (HE-486). */
public interface PlatformHealthQuery {

    PlatformHealth check();
}
