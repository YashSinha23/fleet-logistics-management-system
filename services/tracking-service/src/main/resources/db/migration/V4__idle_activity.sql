ALTER TABLE driver_location_reports ADD COLUMN idle_activity TEXT
    CHECK (idle_activity IN ('ROAMING', 'WAITING', 'REPOSITIONING'));
