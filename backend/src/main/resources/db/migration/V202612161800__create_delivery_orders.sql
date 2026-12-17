-- HE-215: the delivery orders of the simulated order generator (Product Specification 3.1, 4.4).
-- external_id is the order's id in the generator: an order delivered twice by MQTT (QoS 1) is stored
-- once. distance_km is computed by the platform from the store's location, never sent by a client;
-- above 0, as in bookings, so that every stored order can be booked.
-- booking_id is the latest booking made for the order: the order is taken while that booking is
-- reserved, in use or ended, and open again when it expired or was cancelled.
CREATE TABLE delivery_orders (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    external_id      VARCHAR(64)   NOT NULL CONSTRAINT delivery_orders_external_id_unique UNIQUE,
    store_id         BIGINT        NOT NULL REFERENCES stores (id),
    delivery_address TEXT          NOT NULL CHECK (char_length(delivery_address) BETWEEN 1 AND 200),
    latitude         DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude        DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    distance_km      NUMERIC(6, 2) NOT NULL CHECK (distance_km > 0),
    created_at       TIMESTAMPTZ   NOT NULL,
    booking_id       BIGINT        REFERENCES bookings (id) ON DELETE SET NULL
);

CREATE INDEX delivery_orders_store_created_idx ON delivery_orders (store_id, created_at DESC);
