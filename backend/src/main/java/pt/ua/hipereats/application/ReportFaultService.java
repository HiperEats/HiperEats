package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.ReportFaultUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.UnresolvedFaultQuery;
import pt.ua.hipereats.application.port.out.UseInProgressRepository;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaRule;

/**
 * A scooter reports a fault in its telemetry (HE-197, BR8). An available scooter goes to maintenance
 * with an open ticket. A fault during a use is stored on its booking and handled when the use ends
 * (HE-34).
 *
 * <p>In any other state nothing changes: a scooter in maintenance already has its ticket, and the
 * specification gives a reserved scooter no way to maintenance. The scooter repeats its fault in every
 * reading, so a reserved or inactive one goes to maintenance with the first reading after it becomes
 * available.
 */
@Service
public class ReportFaultService implements ReportFaultUseCase {

    private static final Logger log = LoggerFactory.getLogger(ReportFaultService.class);

    private final ScooterRepository scooters;
    private final UseInProgressRepository uses;
    private final BookingRepository bookings;
    private final MaintenanceTicketRepository tickets;
    private final UnresolvedFaultQuery unresolvedFaults;
    private final SlaRule sla;
    private final Clock clock;

    public ReportFaultService(
            ScooterRepository scooters,
            UseInProgressRepository uses,
            BookingRepository bookings,
            MaintenanceTicketRepository tickets,
            UnresolvedFaultQuery unresolvedFaults,
            SlaRule sla,
            Clock clock) {
        this.scooters = scooters;
        this.uses = uses;
        this.bookings = bookings;
        this.tickets = tickets;
        this.unresolvedFaults = unresolvedFaults;
        this.sla = sla;
        this.clock = clock;
    }

    /**
     * The scooter stays locked until the transaction ends, so that a booking, or the end of a use,
     * cannot start from the state this one read.
     */
    @Override
    @Transactional
    public void report(String scooterCode, String faultCode, Instant reportedAt) {
        scooters.findAndLock(scooterCode)
                .ifPresentOrElse(
                        scooter -> handle(scooter, faultCode, reportedAt),
                        () -> log.debug("Fault of unknown scooter {} ignored", scooterCode));
    }

    private void handle(Scooter scooter, String faultCode, Instant reportedAt) {
        switch (scooter.state()) {
            case AVAILABLE -> sendToMaintenance(scooter, faultCode);
            case IN_USE -> keepOnTheUse(scooter.code(), faultCode, reportedAt);
            case RESERVED, MAINTENANCE, INACTIVE, RETIRED ->
                log.debug(
                        "Fault {} of scooter {} changes nothing: it is {}", faultCode, scooter.code(), scooter.state());
        }
    }

    /**
     * The operator can put a scooter back in service without a repair (deactivate, then activate). It then
     * goes back to maintenance with the ticket it has: one fault has one ticket, and one deadline (BR9).
     */
    private void sendToMaintenance(Scooter scooter, String faultCode) {
        scooters.update(scooter.sendToMaintenance(), scooter.state());
        if (unresolvedFaults.hasUnresolvedTicket(scooter.code(), faultCode)) {
            log.info("Scooter {} still reports {}: back to maintenance, with its ticket", scooter.code(), faultCode);
            return;
        }
        Instant now = clock.instant();
        tickets.save(MaintenanceTicket.fault(scooter.code(), faultCode, now, sla.deadlineFor(now), null));
        log.info("Scooter {} reported {}: sent to maintenance", scooter.code(), faultCode);
    }

    /** A reading taken before the use started is not of this use, and a repeated fault is already stored. */
    private void keepOnTheUse(String scooterCode, String faultCode, Instant reportedAt) {
        uses.findUseInProgress(scooterCode)
                .filter(use -> !reportedAt.isBefore(use.startedAt()))
                .filter(use -> !faultCode.equals(use.faultCode()))
                .ifPresent(use -> bookings.save(use.reportFault(faultCode)));
    }
}
