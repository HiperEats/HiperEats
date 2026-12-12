package pt.ua.hipereats.application.port.in;

import java.util.List;

/** Inbound port: the open tickets by SLA deadline, for the operator dashboard (HE-62). */
public interface OpenTicketsQuery {

    /**
     * Every ticket that is not resolved, assigned or not, with the earliest deadline first (BR9). Each one says
     * whether the account with this email can close it (HE-203).
     *
     * @param actorEmail the email of the caller, as the token gives it
     */
    List<OpenTicket> openTickets(String actorEmail);
}
