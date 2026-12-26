package com.venuelookup.venues.service;

import java.util.UUID;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.repository.VenueImageRepository;
import com.venuelookup.venues.storage.ImageStorageKeys;
import com.venuelookup.venues.storage.ImageStoragePort;
import org.springframework.stereotype.Service;

/** A storage identifier is not an access credential. Check current listing state first. */
@Service
public class VenueImageAccessService {
    private final VenueImageRepository images;
    private final ImageStoragePort storage;

    public VenueImageAccessService(VenueImageRepository images, ImageStoragePort storage) {
        this.images = images;
        this.storage = storage;
    }

    public ImageStoragePort.ImageContent read(String key, UUID ownerId, boolean admin) {
        ImageStorageKeys.requireValid(key);
        boolean allowed = images.existsByStorageKeyAndVenue_Status(key, VenueStatus.APPROVED)
                || (admin && images.existsByStorageKey(key))
                || (ownerId != null && images.existsByStorageKeyAndVenue_OwnerProfile_User_Id(key, ownerId));
        if (!allowed) throw new VenueNotFoundException();
        return storage.load(key);
    }
}
