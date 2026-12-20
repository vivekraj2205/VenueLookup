-- Optional catalogue maintenance with psql; never runs as a migration.
-- Supply BOTH exact, independently matched catalogue venue UUIDs.
-- Aborts without writing if either approved room identity does not match.
\set ON_ERROR_STOP on
BEGIN;

CREATE TEMP TABLE reviewed_fit_import (payload jsonb NOT NULL) ON COMMIT DROP;
-- Supply the source JSON as a psql variable, not document text at runtime.
INSERT INTO reviewed_fit_import VALUES (:'facts_json'::jsonb);
CREATE TEMP TABLE reviewed_fit_mapping (catalogue_name text, venue_id uuid) ON COMMIT DROP;
INSERT INTO reviewed_fit_mapping VALUES
    ('Zilker Botanical Garden — Memorial Arch', :'memorial_arch_id'::uuid),
    ('Austin Central Library — Special Event Center', :'special_event_center_id'::uuid);

DO $$
BEGIN
    IF (
        SELECT COUNT(*) FROM reviewed_fit_import i
        CROSS JOIN LATERAL jsonb_array_elements(i.payload) AS source(fact)
        JOIN reviewed_fit_mapping m ON m.catalogue_name = fact->>'catalogueName'
        JOIN venues v ON v.id = m.venue_id
        WHERE v.status = 'APPROVED'
          AND v.name = m.catalogue_name
          AND v.city = fact->>'city'
          AND v.state_code = fact->>'state'
    ) <> 2 THEN
        RAISE EXCEPTION 'Expected two already-approved exact room matches; no facts imported';
    END IF;
END
$$;

INSERT INTO venue_fit_facts (
    venue_id, banquet_capacity, standing_capacity, capacity_source_url,
    outside_catering_policy, catering_source_url, reviewed_on
)
SELECT m.venue_id, (fact->>'banquetCapacity')::integer, (fact->>'standingCapacity')::integer,
       fact->>'capacitySourceUrl', fact->>'outsideCateringPolicy', fact->>'cateringSourceUrl',
       (fact->>'reviewedOn')::date
FROM reviewed_fit_import i
CROSS JOIN LATERAL jsonb_array_elements(i.payload) AS source(fact)
JOIN reviewed_fit_mapping m ON m.catalogue_name = fact->>'catalogueName'
ON CONFLICT (venue_id) DO UPDATE SET
    banquet_capacity = EXCLUDED.banquet_capacity,
    standing_capacity = EXCLUDED.standing_capacity,
    capacity_source_url = EXCLUDED.capacity_source_url,
    outside_catering_policy = EXCLUDED.outside_catering_policy,
    catering_source_url = EXCLUDED.catering_source_url,
    reviewed_on = EXCLUDED.reviewed_on
WHERE venue_fit_facts.reviewed_on <= EXCLUDED.reviewed_on;

COMMIT;
