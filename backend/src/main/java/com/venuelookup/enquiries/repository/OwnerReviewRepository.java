package com.venuelookup.enquiries.repository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.venuelookup.enquiries.dto.EnquiryLayout;
import com.venuelookup.enquiries.dto.OwnerReviewShare.*;

@Repository
public class OwnerReviewRepository {
    private final JdbcTemplate jdbc;
    public OwnerReviewRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // All grant operations match the explicitly checked owner profile to the current listing.
    public boolean verify(UUID admin, UUID venue, UUID profile) {
        return !jdbc.queryForList("""
                INSERT INTO enquiry_owner_verifications(id,venue_id,owner_profile_id,verified_by)
                SELECT ?,v.id,p.id,? FROM venues v JOIN venue_owner_profiles p ON p.id=v.owner_profile_id
                JOIN users u ON u.id=p.user_id WHERE v.id=? AND p.id=? AND v.status='APPROVED'
                AND u.role='OWNER' FOR SHARE OF v,p,u
                ON CONFLICT (venue_id) DO NOTHING RETURNING id
                """, UUID.class, UUID.randomUUID(), admin, venue, profile).isEmpty();
    }

    public boolean existingVerification(UUID venue, UUID profile) {
        return !jdbc.queryForList("""
                SELECT g.id FROM enquiry_owner_verifications g JOIN venues v ON v.id=g.venue_id
                JOIN venue_owner_profiles p ON p.id=v.owner_profile_id JOIN users u ON u.id=p.user_id
                WHERE g.venue_id=? AND g.owner_profile_id=? AND p.id=g.owner_profile_id
                  AND v.status='APPROVED' AND u.role='OWNER' FOR SHARE OF g,v,p,u
                """, UUID.class, venue, profile).isEmpty();
    }

    public void revokeVerification(UUID venue) {
        jdbc.update("DELETE FROM enquiry_owner_verifications WHERE venue_id=?", venue);
    }

    private static final String CURRENT = """
            FROM enquiry_review_requests r
            JOIN venues v ON v.id=r.venue_id
            JOIN venue_owner_profiles p ON p.id=v.owner_profile_id
            JOIN users u ON u.id=p.user_id
            JOIN enquiry_owner_verifications g ON g.venue_id=v.id AND g.owner_profile_id=p.id
            JOIN venue_fit_facts f ON f.venue_id=v.id
            WHERE r.status='CHECKED' AND v.status='APPROVED' AND u.role='OWNER'
              AND r.event_date>=CURRENT_DATE AND v.capacity>=r.guest_count
              AND f.reviewed_on BETWEEN CURRENT_DATE-90 AND CURRENT_DATE
              AND (CASE r.layout WHEN 'BANQUET' THEN f.banquet_capacity
                   WHEN 'STANDING' THEN f.standing_capacity END)>=r.guest_count
              AND (NOT r.outside_catering_required OR
                   (f.outside_catering_policy='ALLOWED' AND f.catering_conditions IS NULL))
            """;

    public Optional<Recipient> recipient(UUID customer, UUID reference) {
        return jdbc.query("""
                SELECT g.id,v.name,p.business_name,
                (SELECT s.shared_at FROM enquiry_owner_shares s WHERE s.review_reference=r.reference AND s.verification_id=g.id) shared_at
                """ + CURRENT + " AND EXISTS (SELECT 1 FROM users c WHERE c.id=r.customer_id AND c.role='CUSTOMER') AND r.customer_id=? AND r.reference=?",
                (rs,n)-> new Recipient(rs.getObject("id",UUID.class),rs.getString("name"),
                        rs.getString("business_name"),rs.getObject("shared_at",OffsetDateTime.class)),
                customer,reference).stream().findFirst();
    }

    public boolean share(UUID customer, UUID reference, UUID verification) {
        // Fresh eligibility, exact recipient, and durable consent in a single statement.
        return !jdbc.queryForList("""
                INSERT INTO enquiry_owner_shares(review_reference,verification_id)
                SELECT r.reference,g.id
                """ + CURRENT + """
                 AND EXISTS (SELECT 1 FROM users c WHERE c.id=r.customer_id AND c.role='CUSTOMER') AND r.customer_id=? AND r.reference=? AND g.id=?
                 FOR SHARE OF g,v,p,u,f
                 ON CONFLICT (review_reference) DO UPDATE SET verification_id=EXCLUDED.verification_id
                    WHERE enquiry_owner_shares.verification_id=EXCLUDED.verification_id
                 RETURNING review_reference
                """, UUID.class, customer, reference, verification).isEmpty();
    }

    public void revokeShare(UUID customer, UUID reference) {
        jdbc.update("""
                DELETE FROM enquiry_owner_shares s USING enquiry_review_requests r
                WHERE s.review_reference=r.reference AND r.reference=? AND r.customer_id=?
                """, reference, customer);
    }

    public List<OwnerEvent> list(UUID owner, int size, int page) {
        // One scoped query rechecks the current owner association and fit on every read.
        return jdbc.query("""
                SELECT r.reference,r.venue_id,r.event_date,r.guest_count,r.layout,r.outside_catering_required
                """ + CURRENT + """
                AND u.id=? AND EXISTS (SELECT 1 FROM enquiry_owner_shares s
                    WHERE s.review_reference=r.reference AND s.verification_id=g.id)
                ORDER BY r.created_at,r.reference LIMIT ? OFFSET ?
                """, (rs,n)->new OwnerEvent(rs.getObject("reference",UUID.class),
                rs.getObject("venue_id",UUID.class),rs.getObject("event_date",LocalDate.class),
                rs.getInt("guest_count"),EnquiryLayout.valueOf(rs.getString("layout")),
                rs.getBoolean("outside_catering_required")),owner,size,(long)size*page);
    }
}
