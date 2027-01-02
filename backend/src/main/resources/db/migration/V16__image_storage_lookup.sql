-- Each generated storage key belongs to at most one listing; external URLs have NULL keys.
CREATE UNIQUE INDEX uq_venue_images_storage_key ON venue_images(storage_key) WHERE storage_key IS NOT NULL;
