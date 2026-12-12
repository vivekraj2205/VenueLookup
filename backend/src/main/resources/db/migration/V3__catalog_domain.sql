ALTER TABLE venues
    ADD COLUMN reviewed_by UUID,
    ADD COLUMN reviewed_at TIMESTAMPTZ,
    ADD COLUMN rejection_reason VARCHAR(1000);

UPDATE venues
SET rejection_reason = 'Reason unavailable for listing rejected before moderation history was introduced.'
WHERE status = 'REJECTED' AND rejection_reason IS NULL;

ALTER TABLE venues
    ADD CONSTRAINT fk_venues_reviewed_by
        FOREIGN KEY (reviewed_by) REFERENCES users (id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_venues_rejection_reason
        CHECK (status <> 'REJECTED' OR (rejection_reason IS NOT NULL AND BTRIM(rejection_reason) <> ''));

CREATE TABLE venue_event_types (
    venue_id UUID NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    CONSTRAINT pk_venue_event_types PRIMARY KEY (venue_id, event_type),
    CONSTRAINT fk_venue_event_types_venue
        FOREIGN KEY (venue_id) REFERENCES venues (id) ON DELETE CASCADE,
    CONSTRAINT ck_venue_event_types_value CHECK (event_type IN (
        'Birthday', 'Wedding', 'Baby Shower', 'Corporate Event',
        'Engagement', 'Private Party', 'Photoshoot', 'Workshop'
    ))
);

CREATE INDEX ix_venue_event_types_type_venue ON venue_event_types (event_type, venue_id);

ALTER TABLE venue_amenities
    ADD CONSTRAINT ck_venue_amenities_canonical CHECK (amenity_name IN (
        'Parking', 'Kitchen', 'Wi-Fi', 'Pool', 'Wheelchair access',
        'Outdoor space', 'Air conditioning', 'Tables & chairs',
        'Sound system', 'Pet friendly', 'Near airport'
    ));

ALTER TABLE venue_images ADD COLUMN storage_key VARCHAR(512);

CREATE TABLE venue_moderation_events (
    id UUID PRIMARY KEY,
    venue_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    from_status VARCHAR(16) NOT NULL,
    to_status VARCHAR(16) NOT NULL,
    rejection_reason VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_venue_moderation_events_venue
        FOREIGN KEY (venue_id) REFERENCES venues (id) ON DELETE RESTRICT,
    CONSTRAINT fk_venue_moderation_events_actor
        FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_venue_moderation_events_from_status
        CHECK (from_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_venue_moderation_events_to_status
        CHECK (to_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_venue_moderation_events_transition CHECK (
        (from_status = 'PENDING' AND to_status IN ('APPROVED', 'REJECTED'))
        OR (from_status = 'REJECTED' AND to_status = 'PENDING')
        OR (from_status = 'APPROVED' AND to_status = 'PENDING')
    ),
    CONSTRAINT ck_venue_moderation_events_rejection_reason
        CHECK (to_status <> 'REJECTED' OR (rejection_reason IS NOT NULL AND BTRIM(rejection_reason) <> ''))
);

CREATE INDEX ix_venue_moderation_events_venue_created
    ON venue_moderation_events (venue_id, created_at DESC);

INSERT INTO venue_event_types (venue_id, event_type)
SELECT v.id, event.event_type
FROM venues v
CROSS JOIN (VALUES
    ('Birthday'),
    ('Baby Shower'),
    ('Engagement'),
    ('Private Party')
) AS event(event_type);

INSERT INTO venue_event_types (venue_id, event_type)
SELECT v.id, 'Wedding'
FROM venues v
WHERE v.capacity >= 40
  AND EXISTS (
      SELECT 1 FROM venue_amenities a
      WHERE a.venue_id = v.id AND a.amenity_name = 'Parking'
  );

INSERT INTO venue_event_types (venue_id, event_type)
SELECT v.id, event.event_type
FROM venues v
CROSS JOIN (VALUES ('Corporate Event'), ('Workshop')) AS event(event_type)
WHERE EXISTS (
    SELECT 1 FROM venue_amenities a
    WHERE a.venue_id = v.id AND a.amenity_name = 'Wi-Fi'
);

INSERT INTO venue_event_types (venue_id, event_type)
SELECT v.id, 'Photoshoot'
FROM venues v
WHERE v.venue_type ~* '(studio|loft|garden|estate|creative)'
   OR EXISTS (
       SELECT 1 FROM venue_amenities a
       WHERE a.venue_id = v.id AND a.amenity_name = 'Outdoor space'
   );
