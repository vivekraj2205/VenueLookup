-- Never infer a country from a legacy state code, or convert legacy INR floors.
-- Legacy rows remain intact but outside the explicit US shortlist.
ALTER TABLE venues ADD COLUMN country_code VARCHAR(2);
ALTER TABLE venues ADD CONSTRAINT venue_us_market_location CHECK (
    country_code IS NULL OR (country_code = 'US' AND state_code IN ('AL','AK','AZ','AR','CA','CO','CT','DE','DC','FL','GA','HI','ID','IL','IN','IA','KS','KY','LA','ME','MD','MA','MI','MN','MS','MO','MT','NE','NV','NH','NJ','NM','NY','NC','ND','OH','OK','OR','PA','RI','SC','SD','TN','TX','UT','VT','VA','WA','WV','WI','WY'))
);
CREATE INDEX ix_venues_us_state_city ON venues(state_code, LOWER(city), capacity)
    WHERE country_code = 'US' AND status = 'APPROVED';
-- Changing market identity invalidates previous room/recipient evidence even if
-- city and state did not change. Existing legacy records are not relabelled.
CREATE FUNCTION invalidate_changed_market() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.country_code IS DISTINCT FROM NEW.country_code THEN
        DELETE FROM venue_fit_facts WHERE venue_id=NEW.id;
        DELETE FROM enquiry_owner_verifications WHERE venue_id=NEW.id;
        DELETE FROM venue_budget_floors WHERE venue_id=NEW.id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invalidate_changed_market_after_update
AFTER UPDATE OF country_code ON venues FOR EACH ROW EXECUTE FUNCTION invalidate_changed_market();

-- Independently reviewed unconditional minimum total venue spend in USD cents only.
-- Not a quote, hourly price, package estimate or availability guarantee.
-- Bind to the exact verified owner association; revocation removes evidence.
CREATE TABLE venue_usd_budget_floors (
    venue_id UUID PRIMARY KEY REFERENCES venues(id) ON DELETE CASCADE,
    verification_id UUID NOT NULL REFERENCES enquiry_owner_verifications(id) ON DELETE CASCADE,
    minimum_total_usd_cents BIGINT NOT NULL CHECK (minimum_total_usd_cents BETWEEN 1 AND 1000000000),
    currency CHAR(3) NOT NULL DEFAULT 'USD' CHECK (currency = 'USD'),
    source_url VARCHAR(2048) NOT NULL CHECK (source_url LIKE 'https://%'),
    reviewed_on DATE NOT NULL,
    revision UUID NOT NULL DEFAULT gen_random_uuid(),
    recorded_by UUID REFERENCES users(id) ON DELETE SET NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_usd_budget_floor_verification ON venue_usd_budget_floors(verification_id);
-- Any meaningful listing edit can invalidate the mapping or price context.
-- A new review is required; never inherit a floor after withdrawal/reapproval.
CREATE FUNCTION invalidate_usd_budget_floor() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status <> 'APPROVED' OR
       (OLD.owner_profile_id, OLD.name, OLD.venue_type, OLD.street_address, OLD.city,
        OLD.state_code, OLD.country_code, OLD.capacity, OLD.description, OLD.pricing_unit, OLD.price,
        OLD.discount_percent, OLD.indoor, OLD.updated_at)
       IS DISTINCT FROM
       (NEW.owner_profile_id, NEW.name, NEW.venue_type, NEW.street_address, NEW.city,
        NEW.state_code, NEW.country_code, NEW.capacity, NEW.description, NEW.pricing_unit, NEW.price,
        NEW.discount_percent, NEW.indoor, NEW.updated_at) THEN
        DELETE FROM venue_usd_budget_floors WHERE venue_id=NEW.id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invalidate_usd_budget_floor_after_update AFTER UPDATE ON venues
FOR EACH ROW EXECUTE FUNCTION invalidate_usd_budget_floor();
