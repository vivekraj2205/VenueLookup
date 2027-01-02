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
			Files.write(destination, bytes, java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE);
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
			if (!Files.isRegularFile(source, java.nio.file.LinkOption.NOFOLLOW_LINKS))
				throw new ImageStorageException("Stored image is unavailable", null);
			byte[] bytes;
			try (var input = Files.newInputStream(source, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
				bytes = input.readNBytes(ImageProcessor.MAX_UPLOAD_BYTES + 1);
			}
			if (bytes.length > ImageProcessor.MAX_UPLOAD_BYTES) throw new ImageStorageException("Stored image exceeds size limit", null);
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
