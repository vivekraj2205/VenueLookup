package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.venuelookup.venues.storage.ImageProcessingException;
import com.venuelookup.venues.storage.LocalImageStorageAdapter;

class LocalImageStorageAdapterTest {

	@Test
	void storesReadsAndDeletesOnlyServerKeyedImages(@TempDir Path directory) {
		LocalImageStorageAdapter storage = new LocalImageStorageAdapter(directory.toString());
		byte[] image = new byte[] { 1, 2, 3 };

		var stored = storage.store(image, "image/png", "png");

		assertEquals("/api/v1/images/" + stored.storageKey(), stored.url());
		assertArrayEquals(image, storage.load(stored.storageKey()).bytes());
		assertThrows(ImageProcessingException.class, () -> storage.load("../secrets.png"));
		storage.delete(stored.storageKey());
	}
}
