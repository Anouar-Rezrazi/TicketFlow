-- step-10: each booking belongs to the Keycloak account (the "sub" claim) that made it.
-- Bookings made before this step have no owner (NULL): only an administrator can see them.
ALTER TABLE bookings ADD COLUMN owner_id VARCHAR(64);
CREATE INDEX idx_bookings_owner ON bookings (owner_id, created_at DESC);
