-- Closed vocabulary only, no user text. Existing rows have no recorded extras.
ALTER TABLE enquiry_drafts ADD COLUMN confirmation_needs TEXT[] NOT NULL DEFAULT '{}';
ALTER TABLE enquiry_review_requests ADD COLUMN confirmation_needs TEXT[] NOT NULL DEFAULT '{}';
ALTER TABLE enquiry_drafts ADD CONSTRAINT draft_confirmation_needs_allowed CHECK (cardinality(confirmation_needs) <= 8 AND array_position(confirmation_needs, NULL) IS NULL AND confirmation_needs <@ ARRAY['food or refreshments', 'DJ or live music', 'games or activities', 'event date or date range', 'event duration', 'decor or venue style', 'discount or promotional terms', 'A/V equipment or projector']::text[]);
ALTER TABLE enquiry_review_requests ADD CONSTRAINT review_confirmation_needs_allowed CHECK (cardinality(confirmation_needs) <= 8 AND array_position(confirmation_needs, NULL) IS NULL AND confirmation_needs <@ ARRAY['food or refreshments', 'DJ or live music', 'games or activities', 'event date or date range', 'event duration', 'decor or venue style', 'discount or promotional terms', 'A/V equipment or projector']::text[]);
ALTER TABLE enquiry_review_requests ADD CONSTRAINT review_confirmation_needs_status
    CHECK (status NOT IN ('CHECKED','WITHDRAWN') OR cardinality(confirmation_needs)=0);
