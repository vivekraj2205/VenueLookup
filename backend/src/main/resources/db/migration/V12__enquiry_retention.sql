-- The previous version did not record draft age; begin the inactivity clock at migration.
ALTER TABLE enquiry_drafts ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
CREATE INDEX ix_enquiry_draft_retention ON enquiry_drafts(updated_at);
CREATE INDEX ix_enquiry_draft_date ON enquiry_drafts(event_date);
CREATE INDEX ix_enquiry_review_retention ON enquiry_review_requests(created_at) WHERE status<>'WITHDRAWN';
CREATE INDEX ix_enquiry_review_date ON enquiry_review_requests(event_date) WHERE status<>'WITHDRAWN';
CREATE INDEX ix_enquiry_review_tombstones ON enquiry_review_requests(withdrawn_at) WHERE status='WITHDRAWN';
