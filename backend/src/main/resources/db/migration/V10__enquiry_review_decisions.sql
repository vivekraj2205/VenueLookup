-- An internal disposition is not venue consent, confirmed availability, or a reservation.
ALTER TABLE enquiry_review_requests
    DROP CONSTRAINT enquiry_review_requests_status_check,
    DROP CONSTRAINT enquiry_review_requests_check;
ALTER TABLE enquiry_review_requests
    ADD COLUMN reviewed_at TIMESTAMPTZ,
    ADD COLUMN reviewed_by UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD CONSTRAINT enquiry_review_status_check
        CHECK (status IN ('PENDING_REVIEW','CHECKED','NEEDS_CONFIRMATION','WITHDRAWN')),
    ADD CONSTRAINT enquiry_review_snapshot_check
        CHECK (
            (status IN ('PENDING_REVIEW','CHECKED','NEEDS_CONFIRMATION')
             AND draft_reference IS NOT NULL AND venue_id IS NOT NULL
             AND event_date IS NOT NULL AND guest_count IS NOT NULL AND guest_count BETWEEN 1 AND 10000
             AND layout IS NOT NULL AND layout IN ('UNSPECIFIED','STANDING','BANQUET')
             AND outside_catering_required IS NOT NULL AND withdrawn_at IS NULL
             AND ((status='PENDING_REVIEW' AND reviewed_at IS NULL AND reviewed_by IS NULL)
               OR (status IN ('CHECKED','NEEDS_CONFIRMATION') AND reviewed_at IS NOT NULL)))
            OR (status='WITHDRAWN' AND draft_reference IS NULL AND venue_id IS NULL
                AND event_date IS NULL AND guest_count IS NULL AND layout IS NULL
                AND outside_catering_required IS NULL AND withdrawn_at IS NOT NULL
                AND reviewed_at IS NULL AND reviewed_by IS NULL)
        );
DROP INDEX uq_pending_review_customer;
CREATE UNIQUE INDEX uq_active_review_customer ON enquiry_review_requests(customer_id)
    WHERE status <> 'WITHDRAWN';
