package pt.ua.hipereats.application.port.in;

/** Inbound port: the order adapter hands every order of the generator to this use case (HE-215). */
public interface RecordDeliveryOrderUseCase {

    /** What happened to an order. */
    enum Result {
        /** Stored, with the distance from its store. */
        RECORDED,
        /** Stored before: MQTT delivered it again. */
        IGNORED_DUPLICATE,
        /** No store with that code and a position, so its distance is unknown: dropped. */
        IGNORED_UNKNOWN_STORE,
        /** Farther than the distance a booking can store (9999.99 km): dropped. */
        IGNORED_TOO_FAR,
        /** Less than 5 m from its store, 0.00 km to the hundredth: a booking needs a distance above 0, so dropped. */
        IGNORED_AT_THE_STORE
    }

    Result record(NewDeliveryOrder order);
}
