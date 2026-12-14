-- HE-859: the operator registers a store with its address, as well as its location (latitude and
-- longitude, from HE-34) and fleet capacity. The stores created before have no address (null). The
-- name is unique whatever the case for the stores registered from now on; the application checks it.
ALTER TABLE stores ADD COLUMN address TEXT;
ALTER TABLE stores ADD CONSTRAINT stores_address_length CHECK (char_length(address) BETWEEN 1 AND 200);
