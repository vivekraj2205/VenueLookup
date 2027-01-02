package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.venuelookup.users.entity.User;
import com.venuelookup.users.entity.UserRole;
import com.venuelookup.users.service.UserAccountService;
import com.venuelookup.venues.dto.VenueResponse;
import com.venuelookup.venues.entity.PricingUnit;
import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueEventType;
import com.venuelookup.venues.entity.VenueModerationEvent;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.repository.VenueModerationEventRepository;
import com.venuelookup.venues.repository.VenueRepository;
import com.venuelookup.venues.service.VenueModerationConflictException;
import com.venuelookup.venues.service.VenueModerationService;
import com.venuelookup.venues.service.VenueResponseMapper;

@ExtendWith(MockitoExtension.class)
class VenueModerationServiceTest {

	@Mock
	private VenueRepository venueRepository;

	@Mock
	private VenueModerationEventRepository moderationEventRepository;

	@Mock
	private UserAccountService userAccountService;

	@Mock
	private VenueResponseMapper responseMapper;

	@InjectMocks
	private VenueModerationService moderationService;

	@Test
	void approvalRecordsActorAndTransition() {
		UUID venueId = UUID.randomUUID();
		UUID actorId = UUID.randomUUID();
		User actor = new User("admin@example.test", "Test Admin", null, UserRole.ADMIN);
		Venue venue = pendingVenue();
		when(venueRepository.findLockedById(venueId)).thenReturn(Optional.of(venue));
		when(userAccountService.requireById(actorId)).thenReturn(actor);
		when(responseMapper.mapAll(any())).thenReturn(List.of(venueResponse()));

		var response = moderationService.approve(actorId, venueId);

		assertEquals(VenueStatus.APPROVED, response.status());
		ArgumentCaptor<VenueModerationEvent> eventCaptor = ArgumentCaptor.forClass(VenueModerationEvent.class);
		verify(moderationEventRepository).save(eventCaptor.capture());
		assertEquals(VenueStatus.PENDING, eventCaptor.getValue().getFromStatus());
		assertEquals(VenueStatus.APPROVED, eventCaptor.getValue().getToStatus());
		assertEquals(actor, eventCaptor.getValue().getActor());
	}

	@Test
	void invalidTransitionDoesNotCreateAnAuditEvent() {
		UUID venueId = UUID.randomUUID();
		UUID actorId = UUID.randomUUID();
		User actor = new User("admin@example.test", "Test Admin", null, UserRole.ADMIN);
		Venue venue = pendingVenue();
		venue.approve(actor);
		when(venueRepository.findLockedById(venueId)).thenReturn(Optional.of(venue));
		when(userAccountService.requireById(actorId)).thenReturn(actor);

		assertThrows(VenueModerationConflictException.class, () -> moderationService.approve(actorId, venueId));

		verifyNoInteractions(moderationEventRepository, responseMapper);
	}

	private Venue pendingVenue() {
		return new Venue(
				null,
				"Test venue",
				"Event space",
				"123 Main St",
				"Austin",
				"TX",
				"A test listing",
				PricingUnit.HOUR,
				new BigDecimal("100.00"),
				BigDecimal.ZERO,
				50,
				true,
				EnumSet.of(VenueEventType.BIRTHDAY));
	}

	private VenueResponse venueResponse() {
		return new VenueResponse(
				UUID.randomUUID(),
				"Test venue",
				"Austin",
				"TX",
				"123 Main St",
				"Event space",
				new BigDecimal("100.00"),
				PricingUnit.HOUR,
				50,
				null,
				0,
				null,
				List.of(),
				List.of(),
				"A test listing",
				false,
				BigDecimal.ZERO,
				true,
				java.util.Set.of("Birthday"),
				null, null);
	}
}
