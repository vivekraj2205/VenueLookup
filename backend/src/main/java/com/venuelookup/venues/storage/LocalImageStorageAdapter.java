package com.venuelookup.venues.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.image-storage.provider", havingValue = "local", matchIfMissing = true)
public class LocalImageStorageAdapter implements ImageStoragePort {

	private static final String PUBLIC_URL = "/api/v1/images/";
	private final Path root;

	public LocalImageStorageAdapter(
			@org.springframework.beans.factory.annotation.Value("${app.image-storage.local-path:./var/venue-images}")
			String root) {
		this.root = Path.of(root).toAbsolutePath().normalize();
	}

	@Override
	public StoredImage store(byte[] bytes, String contentType, String extension) {
		String key = UUID.randomUUID() + "." + extension;
		Path destination = resolve(key);
		try {
			Files.createDirectories(root);
			Files.write(destination, bytes);
			return new StoredImage(key, PUBLIC_URL + key, contentType);
		}
		catch (IOException exception) {
			throw new ImageStorageException("Image could not be stored", exception);
		}
	}

	@Override
	public ImageContent load(String storageKey) {
		Path source = resolve(storageKey);
		try {
			byte[] bytes = Files.readAllBytes(source);
			return new ImageContent(bytes, storageKey.endsWith(".png") ? "image/png" : "image/jpeg");
		}
		catch (IOException exception) {
			throw new ImageStorageException("Image could not be loaded", exception);
		}
	}

	@Override
	public void delete(String storageKey) {
		try {
			Files.deleteIfExists(resolve(storageKey));
		}
		catch (IOException exception) {
			throw new ImageStorageException("Image could not be deleted", exception);
		}
	}

	private Path resolve(String key) {
		ImageStorageKeys.requireValid(key);
		Path path = root.resolve(key).normalize();
		if (!path.startsWith(root)) {
			throw new ImageProcessingException("Invalid image storage key");
		}
		return path;
	}
}
