-- Optional catalogue maintenance with psql; never runs as a migration.
-- Supply the exact independently matched, already-approved library room UUID.
\set ON_ERROR_STOP on
BEGIN;
CREATE TEMP TABLE reviewed_fit_import (payload jsonb NOT NULL) ON COMMIT DROP;
INSERT INTO reviewed_fit_import VALUES (:'facts_json'::jsonb);
CREATE TEMP TABLE reviewed_fit_mapping (catalogue_name text PRIMARY KEY, venue_id uuid UNIQUE) ON COMMIT DROP;
INSERT INTO reviewed_fit_mapping VALUES
    ('Austin Central Library — Special Event Center', :'special_event_center_id'::uuid);

DO $$
BEGIN
    -- Reject duplicates, held records, or additional/unmapped entries before any write.
    IF (SELECT jsonb_typeof(payload) FROM reviewed_fit_import) IS DISTINCT FROM 'array'
        OR (SELECT jsonb_array_length(payload) FROM reviewed_fit_import) <> 1 THEN
        RAISE EXCEPTION 'Expected exactly one importable reviewed room';
    END IF;
    IF (
        SELECT COUNT(*) FROM reviewed_fit_import i
        CROSS JOIN LATERAL jsonb_array_elements(i.payload) AS source(fact)
        JOIN reviewed_fit_mapping m ON m.catalogue_name = fact->>'catalogueName'
        JOIN venues v ON v.id = m.venue_id
        WHERE v.status = 'APPROVED'
          AND v.name = m.catalogue_name
          AND v.city = 'Austin' AND v.state_code = 'TX'
          AND v.city = fact->>'city' AND v.state_code = fact->>'state'
          AND (fact->>'reviewedOn')::date <= CURRENT_DATE
    ) <> 1 THEN
        RAISE EXCEPTION 'Expected exact approved reviewed room; no facts imported';
    END IF;
END
$$;

INSERT INTO venue_fit_facts (
    venue_id, banquet_capacity, standing_capacity, capacity_source_url,
    outside_catering_policy, catering_source_url, catering_conditions, reviewed_on
)
SELECT m.venue_id, (fact->>'banquetCapacity')::integer, (fact->>'standingCapacity')::integer,
       fact->>'capacitySourceUrl', fact->>'outsideCateringPolicy', fact->>'cateringSourceUrl',
       fact->>'cateringConditions', (fact->>'reviewedOn')::date
FROM reviewed_fit_import i
CROSS JOIN LATERAL jsonb_array_elements(i.payload) AS source(fact)
JOIN reviewed_fit_mapping m ON m.catalogue_name = fact->>'catalogueName'
ON CONFLICT (venue_id) DO UPDATE SET
    banquet_capacity = EXCLUDED.banquet_capacity,
    standing_capacity = EXCLUDED.standing_capacity,
    capacity_source_url = EXCLUDED.capacity_source_url,
    outside_catering_policy = EXCLUDED.outside_catering_policy,
    catering_source_url = EXCLUDED.catering_source_url,
    catering_conditions = EXCLUDED.catering_conditions,
    reviewed_on = EXCLUDED.reviewed_on
WHERE venue_fit_facts.reviewed_on <= EXCLUDED.reviewed_on;
COMMIT;
