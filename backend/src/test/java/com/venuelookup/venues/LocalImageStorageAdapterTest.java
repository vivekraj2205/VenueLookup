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
	void rejectsOversizedOrSymlinkStorage(@TempDir Path dir) throws Exception {
		var storage = new LocalImageStorageAdapter(dir.toString());
		String key = java.util.UUID.randomUUID() + ".png";
		java.nio.file.Files.write(dir.resolve(key), new byte[com.venuelookup.venues.storage.ImageProcessor.MAX_UPLOAD_BYTES + 1]);
		assertThrows(com.venuelookup.venues.storage.ImageStorageException.class, () -> storage.load(key));
		String link = java.util.UUID.randomUUID() + ".png";
		java.nio.file.Files.createSymbolicLink(dir.resolve(link), dir.resolve(key));
		assertThrows(com.venuelookup.venues.storage.ImageStorageException.class, () -> storage.load(link));
	}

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
