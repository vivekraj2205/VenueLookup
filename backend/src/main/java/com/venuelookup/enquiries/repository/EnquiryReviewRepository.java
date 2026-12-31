package com.venuelookup.enquiries.repository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import com.venuelookup.enquiries.dto.EnquiryLayout;
import com.venuelookup.enquiries.dto.EnquiryReviewDecision.Outcome;
import com.venuelookup.enquiries.dto.EnquiryReviewRequest;
import com.venuelookup.enquiries.dto.EnquiryReviewResponse;

@Repository
public class EnquiryReviewRepository {
    private static final String COLUMNS = "reference, draft_reference, venue_id, event_date, guest_count, "
            + "layout, outside_catering_required, confirmation_needs, status, created_at, withdrawn_at, reviewed_at";
    private static final RowMapper<EnquiryReviewResponse> ROW = (rs, row) -> {
        String layout = rs.getString("layout");
        return new EnquiryReviewResponse(rs.getObject("reference", UUID.class),
                rs.getObject("draft_reference", UUID.class), rs.getObject("venue_id", UUID.class),
                rs.getObject("event_date", LocalDate.class), rs.getObject("guest_count", Integer.class),
                layout == null ? null : EnquiryLayout.valueOf(layout), rs.getObject("outside_catering_required", Boolean.class),
                List.of((String[]) rs.getArray("confirmation_needs").getArray()),
                rs.getString("status"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("withdrawn_at", OffsetDateTime.class), rs.getObject("reviewed_at", OffsetDateTime.class));
    };
    private final JdbcTemplate jdbc;
    public EnquiryReviewRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Serialize review mutations per account, including the rolling daily capacity check. */
    public boolean lockCustomer(UUID customer) {
        return !jdbc.queryForList("SELECT id FROM users WHERE id=? AND role='CUSTOMER' FOR UPDATE", UUID.class, customer).isEmpty();
    }

    // The one-active-request index, retry key and current draft match are enforced in PostgreSQL.
    // No customer-provided account ID or venue contact is accepted.
    public Optional<EnquiryReviewResponse> insert(UUID customer, EnquiryReviewRequest r) {
        return jdbc.query("""
                INSERT INTO enquiry_review_requests
                    (reference,customer_id,request_key,draft_reference,venue_id,event_date,guest_count,
                     layout,outside_catering_required,confirmation_needs,status)
                SELECT ?, d.customer_id, ?, d.reference, d.venue_id, d.event_date,d.guest_count,
                       d.layout,d.outside_catering_required,d.confirmation_needs,'PENDING_REVIEW'
                FROM enquiry_drafts d JOIN users u ON u.id=d.customer_id
                JOIN venues v ON v.id=d.venue_id
                WHERE d.customer_id=? AND u.role='CUSTOMER'
                  AND d.reference=? AND d.venue_id=? AND d.event_date=? AND d.guest_count=?
                  AND d.layout=? AND d.outside_catering_required=? AND d.confirmation_needs=string_to_array(?, '|')
                  AND d.event_date >= CURRENT_DATE AND v.status='APPROVED' AND v.capacity>=d.guest_count
                  AND NOT EXISTS (SELECT 1 FROM venue_fit_facts f WHERE f.venue_id=v.id AND f.reviewed_on BETWEEN CURRENT_DATE-90 AND CURRENT_DATE AND (
                    (CASE d.layout WHEN 'BANQUET' THEN f.banquet_capacity WHEN 'STANDING' THEN f.standing_capacity END)<d.guest_count
                    OR (d.outside_catering_required AND f.outside_catering_policy='NOT_ALLOWED')))
                  AND (SELECT count(*) FROM enquiry_review_requests q
                    WHERE q.customer_id=d.customer_id AND q.created_at >= now()-interval '24 hours') < 10
                ON CONFLICT DO NOTHING RETURNING
                """ + COLUMNS, ROW, UUID.randomUUID(), r.requestKey(), customer, r.draftReference(),
                r.venueId(), r.eventDate(), r.guestCount(), r.layout().name(), r.outsideCateringRequired(), String.join("|", r.confirmationNeeds()))
                .stream().findFirst();
    }

    public Optional<EnquiryReviewResponse> findByKey(UUID customer, UUID requestKey) {
        return jdbc.query("SELECT " + COLUMNS + " FROM enquiry_review_requests WHERE customer_id=? AND request_key=?",
                ROW, customer, requestKey).stream().findFirst();
    }

    public Optional<EnquiryReviewResponse> active(UUID customer) {
        return jdbc.query("SELECT " + COLUMNS + " FROM enquiry_review_requests WHERE customer_id=? AND status<>'WITHDRAWN'",
                ROW, customer).stream().findFirst();
    }

    public void withdraw(UUID customer, UUID reference) {
        jdbc.update("""
                DELETE FROM enquiry_owner_shares s USING enquiry_review_requests r
                WHERE s.review_reference=r.reference AND r.reference=? AND r.customer_id=?
                """, reference, customer);
        // Erase the event snapshot, keeping only account-scoped identity and a retry tombstone.
        jdbc.update("""
                UPDATE enquiry_review_requests SET status='WITHDRAWN', withdrawn_at=now(),
                    draft_reference=NULL, venue_id=NULL, event_date=NULL, guest_count=NULL,
                    layout=NULL, outside_catering_required=NULL, confirmation_needs='{}', reviewed_at=NULL, reviewed_by=NULL
                WHERE customer_id=? AND reference=? AND status<>'WITHDRAWN'
                """, customer, reference);
    }

    public boolean lockReviewer(UUID reviewer) {
        return !jdbc.queryForList("SELECT id FROM users WHERE id=? AND role='ADMIN' FOR SHARE", UUID.class, reviewer).isEmpty();
    }

    public boolean lockCustomerReview(UUID customer, UUID reference) {
        return !jdbc.queryForList("SELECT reference FROM enquiry_review_requests WHERE customer_id=? AND reference=? FOR UPDATE",
                UUID.class, customer, reference).isEmpty();
    }

    public Optional<EnquiryReviewResponse> lockReview(UUID reference) {
        return jdbc.query("SELECT " + COLUMNS + " FROM enquiry_review_requests WHERE reference=? FOR UPDATE",
                ROW, reference).stream().findFirst();
    }

    /** The locks keep the checked facts and listing stable until the disposition commits. */
    public boolean lockAndVerifyCurrentFacts(EnquiryReviewResponse review) {
        return !jdbc.queryForList("""
                SELECT v.id FROM venues v JOIN venue_fit_facts f ON f.venue_id=v.id
                WHERE v.id=? AND v.status='APPROVED' AND v.capacity>=?
                  AND CAST(? AS DATE)>=CURRENT_DATE
                  AND f.reviewed_on BETWEEN CURRENT_DATE-90 AND CURRENT_DATE
                  AND (CASE CAST(? AS VARCHAR) WHEN 'BANQUET' THEN f.banquet_capacity
                       WHEN 'STANDING' THEN f.standing_capacity ELSE NULL END)>=?
                  AND (NOT CAST(? AS BOOLEAN) OR
                       (f.outside_catering_policy='ALLOWED' AND f.catering_conditions IS NULL))
                FOR SHARE OF v,f
                """, UUID.class, review.venueId(), review.guestCount(), review.eventDate(),
                review.layout().name(), review.guestCount(), review.outsideCateringRequired()).isEmpty();
    }

    public Optional<EnquiryReviewResponse> decide(UUID reviewer, UUID reference, Outcome outcome) {
        return jdbc.query("""
                UPDATE enquiry_review_requests SET status=?, reviewed_at=now(), reviewed_by=?
                WHERE reference=? AND status='PENDING_REVIEW' RETURNING
                """ + COLUMNS, ROW, outcome.name(), reviewer, reference).stream().findFirst();
    }

    public List<EnquiryReviewResponse> queue(int size, int page) {
        return jdbc.query("SELECT " + COLUMNS + " FROM enquiry_review_requests WHERE status='PENDING_REVIEW'"
                + " ORDER BY created_at, reference LIMIT ? OFFSET ?", ROW, size, (long) size * page);
    }
}
