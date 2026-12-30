package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.venuelookup.users.service.OwnerProfileService;
import com.venuelookup.venues.repository.VenueAmenityRepository;
import com.venuelookup.venues.repository.VenueImageRepository;
import com.venuelookup.venues.repository.VenueModerationEventRepository;
import com.venuelookup.venues.repository.VenueRepository;
import com.venuelookup.venues.service.OwnerVenueService;
import com.venuelookup.venues.service.VenueNotFoundException;
import com.venuelookup.venues.service.VenueResponseMapper;
import com.venuelookup.venues.storage.ImageProcessor;
import com.venuelookup.venues.storage.ImageStoragePort;

@ExtendWith(MockitoExtension.class)
class OwnerVenueServiceTest {

	@Mock
	private OwnerProfileService ownerProfileService;

	@Mock
	private VenueRepository venueRepository;

	@Mock
	private VenueAmenityRepository amenityRepository;

	@Mock
	private VenueImageRepository imageRepository;

	@Mock
	private VenueModerationEventRepository moderationEventRepository;

	@Mock
	private VenueResponseMapper responseMapper;

	@Mock
	private ImageProcessor imageProcessor;

	@Mock
	private ImageStoragePort imageStorage;

	@InjectMocks
	private OwnerVenueService ownerVenueService;

	@Test
	void hidesAnotherOwnersVenueWhenUpdatingIt() {
		UUID userId = UUID.randomUUID();
		UUID venueId = UUID.randomUUID();
		when(venueRepository.findLockedByIdAndOwnerProfile_User_Id(venueId, userId)).thenReturn(Optional.empty());

		assertThrows(VenueNotFoundException.class, () -> ownerVenueService.update(userId, venueId, null));

		verify(venueRepository).findLockedByIdAndOwnerProfile_User_Id(venueId, userId);
		verifyNoInteractions(
				ownerProfileService,
				amenityRepository,
				imageRepository,
				moderationEventRepository,
				responseMapper,
				imageProcessor,
				imageStorage);
	}
}
