package com.venuelookup.enquiries.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.venuelookup.enquiries.dto.EnquiryReviewRequest;
import com.venuelookup.enquiries.dto.EnquiryReviewResponse;
import com.venuelookup.enquiries.repository.EnquiryReviewRepository;

@Service
public class EnquiryReviewService {
    private final EnquiryReviewRepository reviews;
    public EnquiryReviewService(EnquiryReviewRepository reviews) { this.reviews = reviews; }

    @Transactional
    public EnquiryReviewResponse create(UUID customer, EnquiryReviewRequest request) {
        if (!reviews.lockCustomer(customer)) throw new EnquiryReviewConflictException("Customer account unavailable.");
        // The row lock also serializes review creation and withdrawal for this one account.
        return reviews.insert(customer, request).orElseGet(() ->
                reviews.findByKey(customer, request.requestKey()).map(existing -> {
                    if ("WITHDRAWN".equals(existing.status()) || existing.matches(request)) return existing;
                    throw new EnquiryReviewConflictException("Retry key already used for different details.");
                }).orElseThrow(() -> new EnquiryReviewConflictException(
                        "Review not queued: reload the draft and check current fit, pending request or daily limit.")));
    }
    public Optional<EnquiryReviewResponse> pending(UUID customer) { return reviews.pending(customer); }
    @Transactional
    public void withdraw(UUID customer, UUID reference) {
        if (reviews.lockCustomer(customer)) reviews.withdraw(customer, reference);
    }
    public List<EnquiryReviewResponse> queue(int size, int page) { return reviews.queue(size, page); }
}
