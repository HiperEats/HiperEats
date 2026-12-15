package pt.ua.hipereats.application;

import java.time.Clock;
import java.util.List;
import pt.ua.hipereats.application.port.in.CourierUse;
import pt.ua.hipereats.application.port.in.CourierUsesQuery;
import pt.ua.hipereats.application.port.out.CourierUseRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;

/** The courier dashboard (HE-39). Red step of the TDD cycle: it answers no use until the behaviour is written. */
public class CourierUsesService implements CourierUsesQuery {

    public CourierUsesService(UserAccountRepository accounts, CourierUseRepository uses, Clock clock) {}

    @Override
    public List<CourierUse> usesOf(String courierEmail) {
        return List.of();
    }
}
