-- Step: atomic inventory, temporary holds that expire, idempotent booking creation.

-- 1) Temporary hold: a PENDING booking keeps its seats only until expires_at.
ALTER TABLE bookings ADD COLUMN expires_at TIMESTAMPTZ;

-- 2) Idempotency: the same (customer, Idempotency-Key) can only ever create ONE booking.
--    NULL keys are allowed (and never collide), so old clients keep working.
ALTER TABLE bookings ADD COLUMN idempotency_key VARCHAR(100);
CREATE UNIQUE INDEX uq_bookings_customer_idempotency_key ON bookings (customer_id, idempotency_key);

-- The expiry job only ever looks at pending holds, ordered by their deadline.
CREATE INDEX idx_bookings_pending_expires_at ON bookings (expires_at) WHERE status = 'PENDING';

-- 3) Atomic inventory: one row per event, owned by booking-service.
--    reserved_seats = seats held by PENDING + CONFIRMED bookings.
--    The CHECK constraints are the last line of defence: even a buggy query can never
--    make the stock negative or sell more seats than the capacity.
CREATE TABLE event_inventory (
    event_id       BIGINT PRIMARY KEY,
    capacity       INTEGER NOT NULL,
    reserved_seats INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT chk_inventory_capacity_not_negative CHECK (capacity >= 0),
    CONSTRAINT chk_inventory_reserved_not_negative CHECK (reserved_seats >= 0),
    CONSTRAINT chk_inventory_not_oversold          CHECK (reserved_seats <= capacity)
);
