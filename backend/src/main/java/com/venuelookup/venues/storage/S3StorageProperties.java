package com.venuelookup.venues.storage;

import java.net.URI;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.image-storage.s3")
public record S3StorageProperties(
		URI endpoint,
		String bucket,
		String region,
		String accessKey,
		String secretKey) {
}
