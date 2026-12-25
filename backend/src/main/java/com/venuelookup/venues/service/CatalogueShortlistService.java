package com.venuelookup.venues.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.venuelookup.venues.dto.CatalogueMatch;
import com.venuelookup.venues.dto.VenueFitFacts;

@Service
public class CatalogueShortlistService {

	public enum Layout { UNSPECIFIED, BANQUET, STANDING }

	private final JdbcTemplate jdbc;

	public CatalogueShortlistService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public List<CatalogueMatch> search(String city, int guestCount, Layout layout, boolean outsideCateringRequired,
			String event, String space, List<String> amenities) {
		// Reuse the public catalogue's canonical vocabulary. Never concatenate request values into SQL.
		var criteria = VenueSearchCriteria.create(city, event, guestCount, null, space, amenities, null, 0, 5);
		var parameters = new ArrayList<Object>(List.of(city.strip(), guestCount, layout.name(), outsideCateringRequired));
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
		return jdbc.query("""
				WITH brief AS (
				    SELECT CAST(? AS text) AS city, CAST(? AS integer) AS guests,
				           CAST(? AS text) AS layout, CAST(? AS boolean) AS catering
				), candidates AS (
				    SELECT v.id, v.name, v.city, v.state_code, v.capacity,
				           f.banquet_capacity, f.standing_capacity, f.capacity_source_url,
				           f.outside_catering_policy, f.catering_source_url, f.catering_conditions, f.reviewed_on,
				           CASE b.layout WHEN 'BANQUET' THEN f.banquet_capacity
				                         WHEN 'STANDING' THEN f.standing_capacity END AS layout_capacity,
				           b.guests, b.layout, b.catering
				    FROM venues v CROSS JOIN brief b LEFT JOIN venue_fit_facts f ON f.venue_id = v.id
                        AND f.reviewed_on BETWEEN CURRENT_DATE-90 AND CURRENT_DATE
				    WHERE v.status = 'APPROVED' AND LOWER(v.city) = LOWER(b.city) AND v.capacity >= b.guests%s
				)
				SELECT *, (layout <> 'UNSPECIFIED' AND layout_capacity IS NULL)
				           OR (catering AND (outside_catering_policy IS NULL OR catering_conditions IS NOT NULL)) AS needs_confirmation
				FROM candidates
				WHERE (layout_capacity IS NULL OR layout_capacity >= guests)
				  AND (NOT catering OR outside_catering_policy IS DISTINCT FROM 'NOT_ALLOWED')
				ORDER BY needs_confirmation, LOWER(name), id
				LIMIT 5
				""".formatted(filters), (rs, row) -> {
			var reviewedOn = rs.getObject("reviewed_on", LocalDate.class);
			var facts = reviewedOn == null ? null : new VenueFitFacts(
					rs.getObject("banquet_capacity", Integer.class), rs.getObject("standing_capacity", Integer.class),
					rs.getString("capacity_source_url"), rs.getString("outside_catering_policy"),
					rs.getString("catering_source_url"), rs.getString("catering_conditions"), reviewedOn);
			return new CatalogueMatch(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("city"),
					rs.getString("state_code"), rs.getInt("capacity"), facts, rs.getBoolean("needs_confirmation"),
					criteria.event() == null ? null : criteria.event().label(),
					criteria.indoor() == null ? null : criteria.indoor() ? "indoor" : "outdoor",
					criteria.amenities().stream().map(item -> item.label()).sorted().toList());
		}, parameters.toArray());
	}
}
