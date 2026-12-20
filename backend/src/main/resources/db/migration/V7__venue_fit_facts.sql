CREATE TABLE venue_fit_facts (
    venue_id UUID PRIMARY KEY REFERENCES venues(id) ON DELETE CASCADE,
    banquet_capacity INTEGER CHECK (banquet_capacity > 0),
    standing_capacity INTEGER CHECK (standing_capacity > 0),
    capacity_source_url VARCHAR(2048),
    outside_catering_policy VARCHAR(16) CHECK (outside_catering_policy IN ('ALLOWED', 'NOT_ALLOWED')),
    catering_source_url VARCHAR(2048),
    reviewed_on DATE NOT NULL,
    CHECK (banquet_capacity IS NOT NULL OR standing_capacity IS NOT NULL OR outside_catering_policy IS NOT NULL),
    CHECK ((banquet_capacity IS NOT NULL OR standing_capacity IS NOT NULL) = (capacity_source_url IS NOT NULL)),
    CHECK ((outside_catering_policy IS NOT NULL) = (catering_source_url IS NOT NULL)),
    CHECK (capacity_source_url IS NULL OR capacity_source_url LIKE 'https://%'),
    CHECK (catering_source_url IS NULL OR catering_source_url LIKE 'https://%')
);
