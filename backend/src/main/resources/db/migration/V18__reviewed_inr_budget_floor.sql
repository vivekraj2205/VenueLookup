-- Independently reviewed unconditional minimum total venue spend in INR only.
-- Not a quote, hourly price, package estimate or availability guarantee.
-- Bind to the exact verified owner association; revocation removes evidence.
CREATE TABLE venue_budget_floors (
    venue_id UUID PRIMARY KEY REFERENCES venues(id) ON DELETE CASCADE,
    verification_id UUID NOT NULL REFERENCES enquiry_owner_verifications(id) ON DELETE CASCADE,
    minimum_total_inr BIGINT NOT NULL CHECK (minimum_total_inr BETWEEN 1 AND 1000000000),
    source_url VARCHAR(2048) NOT NULL CHECK (source_url LIKE 'https://%'),
    reviewed_on DATE NOT NULL,
    revision UUID NOT NULL DEFAULT gen_random_uuid(),
    recorded_by UUID REFERENCES users(id) ON DELETE SET NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_budget_floor_verification ON venue_budget_floors(verification_id);
-- Any meaningful listing edit can invalidate the mapping or price context.
-- A new review is required; never inherit a floor after withdrawal/reapproval.
CREATE FUNCTION invalidate_budget_floor() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status <> 'APPROVED' OR
       (OLD.owner_profile_id, OLD.name, OLD.venue_type, OLD.street_address, OLD.city,
        OLD.state_code, OLD.capacity, OLD.description, OLD.pricing_unit, OLD.price,
        OLD.discount_percent, OLD.indoor, OLD.updated_at)
       IS DISTINCT FROM
       (NEW.owner_profile_id, NEW.name, NEW.venue_type, NEW.street_address, NEW.city,
        NEW.state_code, NEW.capacity, NEW.description, NEW.pricing_unit, NEW.price,
        NEW.discount_percent, NEW.indoor, NEW.updated_at) THEN
        DELETE FROM venue_budget_floors WHERE venue_id=NEW.id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invalidate_budget_floor_after_update AFTER UPDATE ON venues
FOR EACH ROW EXECUTE FUNCTION invalidate_budget_floor();
