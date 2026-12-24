package com.venuelookup.enquiries.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bounded hourly housekeeping; scheduler is enabled only for the hosted pilot profile. */
@Service
public class EnquiryRetentionService {
    private final JdbcTemplate jdbc;
    public EnquiryRetentionService(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    @Transactional
    @Scheduled(initialDelay=3600000, fixedDelay=3600000)
    public void purge() {
        // No account deletion here. Withdrawn tombstones outlive the 24h request limit.
        // Row locking + cascade revokes owner sharing as part of deletion.
        jdbc.update("""
            DELETE FROM enquiry_review_requests WHERE reference IN (
                SELECT reference FROM enquiry_review_requests WHERE
                    (status='WITHDRAWN' AND withdrawn_at < now()-interval '7 days')
                    OR (status<>'WITHDRAWN' AND (created_at < now()-interval '90 days'
                        OR event_date < CURRENT_DATE-30))
                ORDER BY created_at,reference LIMIT 500 FOR UPDATE SKIP LOCKED)
            """);
        jdbc.update("""
            DELETE FROM enquiry_drafts WHERE customer_id IN (
                SELECT customer_id FROM enquiry_drafts WHERE
                    updated_at < now()-interval '90 days' OR event_date < CURRENT_DATE-30
                ORDER BY updated_at,customer_id LIMIT 500 FOR UPDATE SKIP LOCKED)
            """);
    }
}
