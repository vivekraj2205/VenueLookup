-- Internal review only, never a reservation or notification.
CREATE TABLE enquiry_review_requests (
    reference UUID PRIMARY KEY,
    customer_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    request_key UUID NOT NULL,
    draft_reference UUID,
    venue_id UUID REFERENCES venues(id) ON DELETE CASCADE,
    event_date DATE,
    guest_count INTEGER,
    layout VARCHAR(20),
    outside_catering_required BOOLEAN,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_REVIEW','WITHDRAWN')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    withdrawn_at TIMESTAMPTZ,
    UNIQUE (customer_id, request_key),
    CHECK ((status = 'PENDING_REVIEW' AND draft_reference IS NOT NULL AND venue_id IS NOT NULL
        AND event_date IS NOT NULL AND guest_count BETWEEN 1 AND 10000 AND guest_count IS NOT NULL
        AND layout IN ('UNSPECIFIED','STANDING','BANQUET') AND layout IS NOT NULL
        AND outside_catering_required IS NOT NULL AND withdrawn_at IS NULL)
      OR (status = 'WITHDRAWN' AND draft_reference IS NULL AND venue_id IS NULL
        AND event_date IS NULL AND guest_count IS NULL AND layout IS NULL
        AND outside_catering_required IS NULL AND withdrawn_at IS NOT NULL))
);
CREATE UNIQUE INDEX uq_pending_review_customer ON enquiry_review_requests(customer_id)
    WHERE status = 'PENDING_REVIEW';
CREATE INDEX ix_review_queue ON enquiry_review_requests(created_at, reference)
    WHERE status = 'PENDING_REVIEW';
