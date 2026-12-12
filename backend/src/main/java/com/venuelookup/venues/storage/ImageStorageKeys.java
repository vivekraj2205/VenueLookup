package com.venuelookup.venues.storage;

public final class ImageStorageKeys {

	private ImageStorageKeys() {
	}

	public static void requireValid(String key) {
		if (key == null || !key.matches(
				"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)")) {
			throw new ImageProcessingException("Invalid image storage key");
		}
	}
}
