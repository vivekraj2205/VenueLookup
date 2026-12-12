package com.venuelookup.venues.storage;

public interface ImageStoragePort {

	StoredImage store(byte[] bytes, String contentType, String extension);

	ImageContent load(String storageKey);

	void delete(String storageKey);

	record StoredImage(String storageKey, String url, String contentType) {
	}

	record ImageContent(byte[] bytes, String contentType) {
	}
}
