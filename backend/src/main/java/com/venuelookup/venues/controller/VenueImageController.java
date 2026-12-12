package com.venuelookup.venues.controller;

import java.time.Duration;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.venuelookup.venues.storage.ImageStoragePort;

@RestController
@RequestMapping("/api/v1/images")
public class VenueImageController {

	private final ImageStoragePort imageStorage;

	public VenueImageController(ImageStoragePort imageStorage) {
		this.imageStorage = imageStorage;
	}

	@GetMapping("/{storageKey}")
	public ResponseEntity<byte[]> getImage(@PathVariable String storageKey) {
		ImageStoragePort.ImageContent image = imageStorage.load(storageKey);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(image.contentType()))
				.cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
				.body(image.bytes());
	}
}
