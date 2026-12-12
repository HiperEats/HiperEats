package pt.ua.hipereats.application.port.in;

import java.util.List;

/** Inbound port: the open tickets by SLA deadline, for the operator dashboard (HE-62). */
public interface OpenTicketsQuery {

    /** Every ticket that is not resolved, assigned or not, with the earliest deadline first (BR9). */
    List<OpenTicket> openTickets();
}
