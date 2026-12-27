ALTER TABLE driver_locations ADD COLUMN h3_cell BIGINT;
CREATE INDEX driver_locations_h3_idx ON driver_locations (h3_cell);
