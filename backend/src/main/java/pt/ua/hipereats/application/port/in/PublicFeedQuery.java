package pt.ua.hipereats.application.port.in;

import java.util.List;

/** Inbound port: the stores as the public GBFS feed shows them (HE-873). */
public interface PublicFeedQuery {

    /** The stores that have a position, ordered by name; a store without one is left out. */
    List<PublicStation> stations();
}
