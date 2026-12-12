package pt.ua.hipereats.application.port.out;

import java.util.List;

/** Outbound port: the tickets still to be resolved, of every store (HE-62). */
public interface OpenTicketRepository {

    /** Every ticket that is not resolved, in no particular order. */
    List<TicketAtStore> findNotResolved();
}
