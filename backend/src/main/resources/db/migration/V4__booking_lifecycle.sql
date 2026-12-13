CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE booking_requests
    ADD COLUMN reference VARCHAR(16),
    ADD COLUMN decided_by UUID,
    ADD COLUMN decided_at TIMESTAMPTZ,
    ADD COLUMN decision_reason VARCHAR(500);

WITH numbered_bookings AS (
    SELECT id, ROW_NUMBER() OVER (ORDER BY id) AS sequence
    FROM booking_requests
)
UPDATE booking_requests booking
SET reference = 'VL-' || LPAD(numbered_bookings.sequence::TEXT, 8, '0')
FROM numbered_bookings
WHERE booking.id = numbered_bookings.id;

ALTER TABLE booking_requests
    ALTER COLUMN reference SET NOT NULL,
    ADD CONSTRAINT fk_booking_requests_decided_by
        FOREIGN KEY (decided_by) REFERENCES users (id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_booking_requests_decision_reason_length
        CHECK (decision_reason IS NULL OR CHAR_LENGTH(decision_reason) <= 500);

CREATE UNIQUE INDEX uq_booking_requests_reference ON booking_requests (reference);

CREATE TABLE booking_events (
    id UUID PRIMARY KEY,
    booking_request_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    from_status VARCHAR(16) NOT NULL,
    to_status VARCHAR(16) NOT NULL,
    reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_booking_events_booking
        FOREIGN KEY (booking_request_id) REFERENCES booking_requests (id) ON DELETE RESTRICT,
    CONSTRAINT fk_booking_events_actor
        FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_booking_events_from_status
        CHECK (from_status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED', 'COMPLETED')),
    CONSTRAINT ck_booking_events_to_status
        CHECK (to_status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED', 'COMPLETED')),
    CONSTRAINT ck_booking_events_transition CHECK (
        (from_status = 'PENDING' AND to_status IN ('ACCEPTED', 'REJECTED', 'CANCELLED'))
        OR (from_status = 'ACCEPTED' AND to_status IN ('CANCELLED', 'COMPLETED'))
    ),
    CONSTRAINT ck_booking_events_reason_length
        CHECK (reason IS NULL OR CHAR_LENGTH(reason) <= 500)
);

CREATE INDEX ix_booking_events_booking_created
    ON booking_events (booking_request_id, created_at DESC);

ALTER TABLE booking_requests
    ADD CONSTRAINT ex_booking_requests_accepted_overlap
    EXCLUDE USING GIST (
        venue_id WITH =,
        TSRANGE(booking_date + start_time, booking_date + end_time, '[)') WITH &&
    )
    WHERE (status = 'ACCEPTED');
