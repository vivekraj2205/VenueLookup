package com.venuelookup.venues.service;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.venuelookup.venues.dto.VenueFitFacts;

@Service
public class VenueFitFactsService {

	private final JdbcTemplate jdbc;

	public VenueFitFactsService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public Optional<VenueFitFacts> find(UUID venueId) {
		return jdbc.query("""
				SELECT f.banquet_capacity, f.standing_capacity, f.capacity_source_url,
				       f.outside_catering_policy, f.catering_source_url, f.catering_conditions, f.reviewed_on
				FROM venue_fit_facts f JOIN venues v ON v.id = f.venue_id
				WHERE v.id = ? AND v.status = 'APPROVED'
                  AND f.reviewed_on BETWEEN CURRENT_DATE-90 AND CURRENT_DATE
				""", (rs, row) -> new VenueFitFacts(
				rs.getObject("banquet_capacity", Integer.class), rs.getObject("standing_capacity", Integer.class),
				rs.getString("capacity_source_url"), rs.getString("outside_catering_policy"),
				rs.getString("catering_source_url"), rs.getString("catering_conditions"), rs.getObject("reviewed_on", LocalDate.class)),
				venueId).stream().findFirst();
	}
}
