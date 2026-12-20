CREATE TABLE enquiry_drafts (
    customer_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    reference UUID NOT NULL UNIQUE,
    venue_id UUID NOT NULL REFERENCES venues(id) ON DELETE CASCADE,
    event_date DATE NOT NULL,
    guest_count INTEGER NOT NULL CHECK (guest_count > 0)
);

CREATE INDEX ix_enquiry_drafts_venue ON enquiry_drafts(venue_id);
