package com.venuelookup.venues.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

@Configuration
@ConditionalOnProperty(name = "app.image-storage.provider", havingValue = "s3")
@EnableConfigurationProperties(S3StorageProperties.class)
public class S3ImageStorageConfiguration {

	@Bean(destroyMethod = "close")
	S3Client s3Client(S3StorageProperties properties) {
		if (isBlank(properties.bucket()) || isBlank(properties.region())
				|| isBlank(properties.accessKey()) || isBlank(properties.secretKey())) {
			throw new IllegalStateException("S3 bucket, region, access key, and secret key must be configured");
		}
		return S3Client.builder()
				.endpointOverride(properties.endpoint())
				.region(Region.of(properties.region()))
				.credentialsProvider(StaticCredentialsProvider.create(
						AwsBasicCredentials.create(properties.accessKey(), properties.secretKey())))
				.serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
				.build();
	}

	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
