package com.venuelookup.enquiries.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.venuelookup.enquiries.dto.OwnerReviewShare.*;
import com.venuelookup.enquiries.repository.EnquiryReviewRepository;
import com.venuelookup.enquiries.repository.OwnerReviewRepository;

@Service
public class OwnerReviewService {
    private final OwnerReviewRepository owners;
    private final EnquiryReviewRepository reviews;
    public OwnerReviewService(OwnerReviewRepository owners, EnquiryReviewRepository reviews) {
        this.owners=owners; this.reviews=reviews;
    }

    @Transactional
    public void verify(UUID admin, UUID venue, Verification request) {
        if (!reviews.lockReviewer(admin) || !Boolean.TRUE.equals(request.independentlyVerified())
                || !(owners.verify(admin,venue,request.expectedOwnerProfileId())
                || owners.existingVerification(venue,request.expectedOwnerProfileId())))
            throw new EnquiryReviewConflictException("Approved listing and independently verified current owner required.");
    }
    @Transactional
    public void revokeVerification(UUID admin, UUID venue) {
        if (!reviews.lockReviewer(admin)) throw new EnquiryReviewConflictException("Reviewer unavailable.");
        owners.revokeVerification(venue);
    }
    public Optional<Recipient> recipient(UUID customer, UUID reference) {
        return owners.recipient(customer,reference);
    }
    @Transactional
    public Recipient share(UUID customer, UUID reference, Consent consent) {
        if (!reviews.lockCustomer(customer) || !Boolean.TRUE.equals(consent.agreedToOwnerReview())
                || !reviews.lockCustomerReview(customer,reference)
                || !owners.share(customer,reference,consent.verificationId()))
            throw new EnquiryReviewConflictException("Owner sharing not available; confirm current recipient and venue fit.");
        return owners.recipient(customer,reference).orElseThrow();
    }
    @Transactional
    public void revokeShare(UUID customer, UUID reference) {
        if (reviews.lockCustomer(customer)) owners.revokeShare(customer,reference);
    }
    public List<OwnerEvent> list(UUID owner,int size,int page) { return owners.list(owner,size,page); }
}
