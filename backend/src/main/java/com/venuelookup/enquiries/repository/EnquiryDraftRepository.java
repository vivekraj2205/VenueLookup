package com.venuelookup.enquiries.repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.venuelookup.enquiries.dto.EnquiryDraftRequest;
import com.venuelookup.enquiries.dto.EnquiryLayout;
import com.venuelookup.enquiries.dto.EnquiryDraftResponse;

@Repository
public class EnquiryDraftRepository {

	private static final RowMapper<EnquiryDraftResponse> DRAFT_ROW = (rs, row) ->
			new EnquiryDraftResponse(rs.getObject("reference", UUID.class),
					rs.getObject("venue_id", UUID.class),
					rs.getObject("event_date", LocalDate.class), rs.getInt("guest_count"),
					EnquiryLayout.valueOf(rs.getString("layout")), rs.getBoolean("outside_catering_required"));

	private final JdbcTemplate jdbc;

	public EnquiryDraftRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public Optional<EnquiryDraftResponse> find(UUID customer) {
		return jdbc.query("""
				SELECT reference, venue_id, event_date, guest_count, layout, outside_catering_required
				FROM enquiry_drafts WHERE customer_id = ?
				""", DRAFT_ROW, customer).stream().findFirst();
	}

	public Optional<EnquiryDraftResponse> save(UUID customer, EnquiryDraftRequest draft) {
		// Select approved venue and check general capacity in the write itself.
		// A retry for the same account retains the original reference.
		return jdbc.query("""
				INSERT INTO enquiry_drafts (customer_id, reference, venue_id, event_date, guest_count, layout, outside_catering_required)
				SELECT u.id, ?, v.id, ?, ?, ?, ?
				FROM users u CROSS JOIN venues v
				WHERE u.id = ? AND u.role = 'CUSTOMER'
				  AND v.id = ? AND v.status = 'APPROVED' AND v.capacity >= ?
				ON CONFLICT (customer_id) DO UPDATE SET
				    venue_id = EXCLUDED.venue_id,
				    event_date = EXCLUDED.event_date,
				    guest_count = EXCLUDED.guest_count,
				    layout = EXCLUDED.layout,
				    outside_catering_required = EXCLUDED.outside_catering_required
				RETURNING reference, venue_id, event_date, guest_count, layout, outside_catering_required
				""", DRAFT_ROW, UUID.randomUUID(), draft.eventDate(), draft.guestCount(),
				draft.layout().name(), draft.outsideCateringRequired(),
				customer, draft.venueId(), draft.guestCount()).stream().findFirst();
	}

	public void delete(UUID customer) {
		jdbc.update("DELETE FROM enquiry_drafts WHERE customer_id = ?", customer);
	}
}
