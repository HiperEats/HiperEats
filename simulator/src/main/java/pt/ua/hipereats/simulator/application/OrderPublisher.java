package pt.ua.hipereats.simulator.application;

/** Outbound port: where the order generator sends its orders (HE-215). The MQTT adapter implements it. */
public interface OrderPublisher {

    void publishOrder(DeliveryOrderMessage order);
}
