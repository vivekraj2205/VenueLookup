-- Approval of a listing is not verification of its owner for enquiry sharing.
CREATE TABLE enquiry_owner_verifications (
    id UUID PRIMARY KEY,
    venue_id UUID NOT NULL UNIQUE REFERENCES venues(id) ON DELETE CASCADE,
    owner_profile_id UUID NOT NULL REFERENCES venue_owner_profiles(id) ON DELETE CASCADE,
    verified_by UUID REFERENCES users(id) ON DELETE SET NULL,
    verified_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
-- No owner access until separately consented. Revoking verification destroys all grants.
CREATE TABLE enquiry_owner_shares (
    review_reference UUID PRIMARY KEY REFERENCES enquiry_review_requests(reference) ON DELETE CASCADE,
    verification_id UUID NOT NULL REFERENCES enquiry_owner_verifications(id) ON DELETE CASCADE,
    shared_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_enquiry_owner_share_verification ON enquiry_owner_shares(verification_id);
