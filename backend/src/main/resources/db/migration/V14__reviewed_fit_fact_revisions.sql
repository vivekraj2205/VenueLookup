-- Existing independently imported facts also get a revision, but no fictitious reviewer.
ALTER TABLE venue_fit_facts ADD COLUMN revision UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE venue_fit_facts ADD COLUMN recorded_by UUID REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE venue_fit_facts ADD COLUMN recorded_at TIMESTAMPTZ NOT NULL DEFAULT now();

-- A listing reused for a different physical room cannot inherit the old room's
-- evidence or independently verified recipient. Changes in capacity also invalidate
-- the old evidence. PostgreSQL runs this in the same listing-edit transaction.
CREATE FUNCTION invalidate_changed_room_evidence() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (OLD.owner_profile_id,OLD.name,OLD.street_address,OLD.city,OLD.state_code,OLD.capacity)
       IS DISTINCT FROM (NEW.owner_profile_id,NEW.name,NEW.street_address,NEW.city,NEW.state_code,NEW.capacity) THEN
        DELETE FROM venue_fit_facts WHERE venue_id=NEW.id;
        DELETE FROM enquiry_owner_verifications WHERE venue_id=NEW.id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invalidate_changed_room_evidence_after_update
AFTER UPDATE OF owner_profile_id,name,street_address,city,state_code,capacity ON venues
FOR EACH ROW EXECUTE FUNCTION invalidate_changed_room_evidence();
