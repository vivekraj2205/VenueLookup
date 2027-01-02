package com.venuelookup.venues.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.venuelookup.venues.dto.CatalogueMatch;
import com.venuelookup.venues.dto.CatalogueCandidatePool;
import com.venuelookup.venues.dto.VenueFitFacts;
import com.venuelookup.venues.dto.VenueBudgetFloor;

@Service
public class CatalogueShortlistService {

	public enum Layout { UNSPECIFIED, BANQUET, STANDING }

	private static final int CANDIDATE_LIMIT = 90;
	private final JdbcTemplate jdbc;

	public CatalogueShortlistService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public List<CatalogueMatch> search(String city, String state, int guestCount, Layout layout, boolean outsideCateringRequired,
			String event, String space, List<String> amenities, Long budgetUsdCents) {
		return query(city, state, guestCount, layout, outsideCateringRequired, event, space, amenities, budgetUsdCents, 5)
                .stream().map(CatalogueCandidatePool.Candidate::match).toList();
    }

    public CatalogueCandidatePool candidates(String city, String state, int guestCount, Layout layout, boolean outsideCateringRequired,
            String event, String space, List<String> amenities, Long budgetUsdCents) {
        var rows = query(city, state, guestCount, layout, outsideCateringRequired, event, space, amenities, budgetUsdCents, CANDIDATE_LIMIT + 1);
        return new CatalogueCandidatePool(rows.stream().limit(CANDIDATE_LIMIT).toList(), rows.size() > CANDIDATE_LIMIT);
    }

    private List<CatalogueCandidatePool.Candidate> query(String city, String state, int guestCount, Layout layout, boolean outsideCateringRequired,
            String event, String space, List<String> amenities, Long budgetUsdCents, int limit) {
        // Reuse the public catalogue's canonical vocabulary. Never concatenate request values into SQL.
		var criteria = VenueSearchCriteria.create(city, event, guestCount, null, space, amenities, null, 0, 5);
		// Legacy city-only callers can only see unclassified rows and cannot apply USD budgets.
        // Explicit state scopes every query to owner-declared and approved US listings.
        if(state!=null) UsMarket.validateState(state);
        if(state==null && (city==null || city.isBlank() || budgetUsdCents!=null))
            throw new InvalidVenueSearchException("state","required","Select a US state for a USD or statewide search.");
        var parameters = new ArrayList<Object>();
        parameters.add(city==null||city.isBlank()?null:city.strip());
        parameters.add(state);
        parameters.add(guestCount); parameters.add(layout.name()); parameters.add(outsideCateringRequired);
		parameters.add(budgetUsdCents);
		var filters = new StringBuilder();
		if (criteria.event() != null) {
			filters.append(" AND EXISTS (SELECT 1 FROM venue_event_types e WHERE e.venue_id = v.id AND e.event_type = ?)");
			parameters.add(criteria.event().label());
		}
		if (criteria.indoor() != null) {
			filters.append(" AND v.indoor = ?");
			parameters.add(criteria.indoor());
		}
		for (var amenity : criteria.amenities()) {
			filters.append(" AND EXISTS (SELECT 1 FROM venue_amenities a WHERE a.venue_id = v.id AND a.amenity_name = ?)");
			parameters.add(amenity.label());
		}
		parameters.add(limit);
		return jdbc.query("""
				WITH brief AS (
				    SELECT CAST(? AS text) AS city, CAST(? AS text) AS state, CAST(? AS integer) AS guests,
				           CAST(? AS text) AS layout, CAST(? AS boolean) AS catering, CAST(? AS bigint) AS budget
				), candidates AS (
				    SELECT v.id, v.name, v.city, v.state_code, v.country_code, v.capacity, v.venue_type, LEFT(v.description, 1000) AS public_description,
                           e.model_key, e.text_sha256, e.vector_i8,
				           f.banquet_capacity, f.standing_capacity, f.capacity_source_url,
				           f.outside_catering_policy, f.catering_source_url, f.catering_conditions, f.reviewed_on,
				           CASE b.layout WHEN 'BANQUET' THEN f.banquet_capacity
				                         WHEN 'STANDING' THEN f.standing_capacity END AS layout_capacity,
				           b.guests, b.layout, b.catering, b.budget, p.minimum_total_usd_cents, p.source_url AS budget_source, p.reviewed_on AS budget_reviewed_on
				    FROM venues v CROSS JOIN brief b LEFT JOIN venue_fit_facts f ON f.venue_id = v.id
                        AND f.reviewed_on BETWEEN CURRENT_DATE-90 AND CURRENT_DATE
                        LEFT JOIN venue_search_embeddings e ON e.venue_id = v.id
                        LEFT JOIN venue_usd_budget_floors p ON p.venue_id = v.id
                            AND v.country_code='US' AND p.currency='USD' AND p.reviewed_on BETWEEN CURRENT_DATE-90 AND CURRENT_DATE
                            AND EXISTS (SELECT 1 FROM enquiry_owner_verifications g
                                JOIN venue_owner_profiles o ON o.id=g.owner_profile_id JOIN users u ON u.id=o.user_id
                                WHERE g.id=p.verification_id AND g.venue_id=v.id AND g.owner_profile_id=v.owner_profile_id
                                    AND u.role='OWNER')
				    WHERE v.status = 'APPROVED' AND ((b.state IS NOT NULL AND v.country_code='US' AND v.state_code=b.state)
                        OR (b.state IS NULL AND v.country_code IS NULL))
                        AND (b.city IS NULL OR LOWER(v.city)=LOWER(b.city)) AND v.capacity >= b.guests%s
				)
				SELECT *, (layout <> 'UNSPECIFIED' AND layout_capacity IS NULL)
				           OR (catering AND (outside_catering_policy IS NULL OR catering_conditions IS NOT NULL)) AS needs_confirmation
				FROM candidates
				WHERE (layout_capacity IS NULL OR layout_capacity >= guests)
				  AND (NOT catering OR outside_catering_policy IS DISTINCT FROM 'NOT_ALLOWED')
                  AND (budget IS NULL OR minimum_total_usd_cents IS NULL OR minimum_total_usd_cents <= budget)
				ORDER BY needs_confirmation, LOWER(name), id
				LIMIT ?
				""".formatted(filters), (rs, row) -> {
			var reviewedOn = rs.getObject("reviewed_on", LocalDate.class);
			var facts = reviewedOn == null ? null : new VenueFitFacts(
					rs.getObject("banquet_capacity", Integer.class), rs.getObject("standing_capacity", Integer.class),
					rs.getString("capacity_source_url"), rs.getString("outside_catering_policy"),
					rs.getString("catering_source_url"), rs.getString("catering_conditions"), reviewedOn);
			var match = new CatalogueMatch(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("city"),
					rs.getString("state_code"), rs.getInt("capacity"), facts, rs.getBoolean("needs_confirmation"),
					criteria.event() == null ? null : criteria.event().label(),
					criteria.indoor() == null ? null : criteria.indoor() ? "indoor" : "outdoor",
					criteria.amenities().stream().map(item -> item.label()).sorted().toList(),
                    budgetUsdCents, rs.getObject("minimum_total_usd_cents", Long.class) == null ? null :
                        new VenueBudgetFloor(java.math.BigDecimal.valueOf(rs.getLong("minimum_total_usd_cents")),"USD",rs.getString("budget_source"),rs.getObject("budget_reviewed_on",LocalDate.class)),rs.getString("country_code"));
            // These two fields are already exposed by the public approved-venue detail endpoint.
            // Owner contact, user IDs, prices, private notes and evidence are not ranking input.
            String text = rs.getString("venue_type") + ". " + rs.getString("public_description");
            return new CatalogueCandidatePool.Candidate(match, text, limit == 5 ? null :
                    CatalogueEmbedding.current(text, rs.getString("model_key"), rs.getString("text_sha256"), rs.getBytes("vector_i8")));
		}, parameters.toArray());
	}
}
