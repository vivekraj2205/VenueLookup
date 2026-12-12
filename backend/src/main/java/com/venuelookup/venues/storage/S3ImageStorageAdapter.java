package com.venuelookup.venues.storage;

import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Component
@ConditionalOnProperty(name = "app.image-storage.provider", havingValue = "s3")
public class S3ImageStorageAdapter implements ImageStoragePort {

	private static final String PUBLIC_URL = "/api/v1/images/";
	private final S3Client s3Client;
	private final S3StorageProperties properties;

	public S3ImageStorageAdapter(S3Client s3Client, S3StorageProperties properties) {
		this.s3Client = s3Client;
		this.properties = properties;
	}

	@Override
	public StoredImage store(byte[] bytes, String contentType, String extension) {
		String key = UUID.randomUUID() + "." + extension;
		s3Client.putObject(
				PutObjectRequest.builder()
						.bucket(properties.bucket())
						.key(key)
						.contentType(contentType)
						.contentLength((long) bytes.length)
						.build(),
				RequestBody.fromBytes(bytes));
		return new StoredImage(key, PUBLIC_URL + key, contentType);
	}

	@Override
	public ImageContent load(String storageKey) {
		ImageStorageKeys.requireValid(storageKey);
		ResponseBytes<GetObjectResponse> response = s3Client.getObjectAsBytes(
				GetObjectRequest.builder().bucket(properties.bucket()).key(storageKey).build());
		String contentType = response.response().contentType();
		if (contentType == null || contentType.isBlank()) {
			contentType = storageKey.endsWith(".png") ? "image/png" : "image/jpeg";
		}
		return new ImageContent(response.asByteArray(), contentType);
	}

	@Override
	public void delete(String storageKey) {
		ImageStorageKeys.requireValid(storageKey);
		s3Client.deleteObject(
				DeleteObjectRequest.builder().bucket(properties.bucket()).key(storageKey).build());
	}
}
