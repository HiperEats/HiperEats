-- The distance each use has covered (HE-198, BR10): the sum of the distances between consecutive positions
-- received during the use, in kilometres to the metre. A use with no recorded distance has no row here.
CREATE TABLE use_distances (
    booking_id  BIGINT        PRIMARY KEY REFERENCES bookings (id) ON DELETE CASCADE,
    distance_km NUMERIC(8, 3) NOT NULL DEFAULT 0 CHECK (distance_km >= 0)
);
