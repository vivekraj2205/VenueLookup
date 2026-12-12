package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.venuelookup.venues.storage.ImageProcessingException;
import com.venuelookup.venues.storage.ImageProcessor;
import com.venuelookup.venues.storage.ProcessedImage;

class ImageProcessorTest {

	private final ImageProcessor processor = new ImageProcessor();

	@Test
	void decodesBySignatureAndReencodesPngWithoutRelyingOnClientType() throws IOException {
		BufferedImage source = new BufferedImage(4, 3, BufferedImage.TYPE_INT_ARGB);
		ByteArrayOutputStream encoded = new ByteArrayOutputStream();
		assertTrue(ImageIO.write(source, "png", encoded));

		ProcessedImage processed = processor.process(encoded.toByteArray());

		assertEquals("image/png", processed.contentType());
		assertEquals("png", processed.extension());
		BufferedImage decoded = ImageIO.read(new java.io.ByteArrayInputStream(processed.bytes()));
		assertEquals(4, decoded.getWidth());
		assertEquals(3, decoded.getHeight());
	}

	@Test
	void rejectsUnsupportedSignaturesAndOversizedInputBeforeDecoding() {
		assertThrows(ImageProcessingException.class, () -> processor.process("not an image".getBytes()));
		assertThrows(ImageProcessingException.class,
				() -> processor.process(new byte[ImageProcessor.MAX_UPLOAD_BYTES + 1]));
	}
}
