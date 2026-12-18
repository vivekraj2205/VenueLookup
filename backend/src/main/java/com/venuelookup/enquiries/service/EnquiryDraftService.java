package com.venuelookup.enquiries.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.venuelookup.enquiries.dto.EnquiryDraftRequest;
import com.venuelookup.enquiries.dto.EnquiryDraftResponse;
import com.venuelookup.enquiries.repository.EnquiryDraftRepository;

@Service
public class EnquiryDraftService {

	private final EnquiryDraftRepository drafts;

	public EnquiryDraftService(EnquiryDraftRepository drafts) {
		this.drafts = drafts;
	}

	public Optional<EnquiryDraftResponse> find(UUID customer) {
		return drafts.find(customer);
	}

	public EnquiryDraftResponse save(UUID customer, EnquiryDraftRequest request) {
		return drafts.save(customer, request).orElseThrow(EnquiryVenueIneligibleException::new);
	}

	public void delete(UUID customer) {
		drafts.delete(customer);
	}
}
