ALTER TABLE venue_fit_facts ADD COLUMN catering_conditions VARCHAR(600);
ALTER TABLE venue_fit_facts ADD CONSTRAINT venue_fit_catering_conditions_check
    CHECK (catering_conditions IS NULL OR
        (outside_catering_policy = 'ALLOWED' AND catering_source_url IS NOT NULL
         AND length(btrim(catering_conditions)) > 0));

-- Withdraw the superseded Memorial Arch facts from earlier optional imports.
-- Only remove the exact old source-backed record, not independent newer research.
DELETE FROM venue_fit_facts f USING venues v
WHERE f.venue_id = v.id
  AND v.name = 'Zilker Botanical Garden — Memorial Arch'
  AND v.city = 'Austin' AND v.state_code = 'TX'
  AND f.capacity_source_url = 'https://zilkergarden.org/wp-content/uploads/2025/12/2026-Rental-Guidebook-Final.pdf#page=6'
  AND f.reviewed_on <= DATE '2026-12-20';
