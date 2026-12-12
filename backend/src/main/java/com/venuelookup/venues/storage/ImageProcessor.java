package com.venuelookup.venues.storage;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.springframework.stereotype.Component;

@Component
public class ImageProcessor {

	public static final int MAX_UPLOAD_BYTES = 10 * 1024 * 1024;
	private static final long MAX_IMAGE_PIXELS = 25_000_000L;

	public ProcessedImage process(byte[] input) {
		if (input == null || input.length == 0) {
			throw new ImageProcessingException("Image file is required");
		}
		if (input.length > MAX_UPLOAD_BYTES) {
			throw new ImageProcessingException("Image must be 10 MB or smaller");
		}

		Format format = detectFormat(input);
		BufferedImage decoded = decode(input);
		if (decoded.getWidth() < 1 || decoded.getHeight() < 1
				|| (long) decoded.getWidth() * decoded.getHeight() > MAX_IMAGE_PIXELS) {
			throw new ImageProcessingException("Image dimensions exceed the supported limit");
		}
		String outputFormat = format == Format.PNG ? "png" : "jpg";
		String contentType = format == Format.PNG ? "image/png" : "image/jpeg";
		BufferedImage cleanImage = reencodeSurface(decoded, format == Format.PNG);
		try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			if (!ImageIO.write(cleanImage, outputFormat, output)) {
				throw new ImageProcessingException("Image format could not be re-encoded");
			}
			byte[] processed = output.toByteArray();
			if (processed.length > MAX_UPLOAD_BYTES) {
				throw new ImageProcessingException("Re-encoded image exceeds the 10 MB limit");
			}
			return new ProcessedImage(processed, contentType, outputFormat);
		}
		catch (IOException exception) {
			throw new ImageProcessingException("Image could not be processed", exception);
		}
	}

	private BufferedImage decode(byte[] input) {
		try (ImageInputStream imageInput = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInput);
			if (!readers.hasNext()) {
				throw new ImageProcessingException("Image content is not a supported JPEG, PNG, or WebP");
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(imageInput, true, true);
				int width = reader.getWidth(0);
				int height = reader.getHeight(0);
				if (width < 1 || height < 1 || (long) width * height > MAX_IMAGE_PIXELS) {
					throw new ImageProcessingException("Image dimensions exceed the supported limit");
				}
				BufferedImage decoded = reader.read(0);
				if (decoded == null) {
					throw new ImageProcessingException("Image content could not be decoded");
				}
				return decoded;
			}
			finally {
				reader.dispose();
			}
		}
		catch (IOException exception) {
			throw new ImageProcessingException("Image content could not be decoded", exception);
		}
	}

	private BufferedImage reencodeSurface(BufferedImage source, boolean preserveAlpha) {
		BufferedImage cleanImage = new BufferedImage(
				source.getWidth(),
				source.getHeight(),
				preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = cleanImage.createGraphics();
		try {
			if (!preserveAlpha) {
				graphics.setColor(Color.WHITE);
				graphics.fillRect(0, 0, cleanImage.getWidth(), cleanImage.getHeight());
			}
			graphics.drawImage(source, 0, 0, null);
		}
		finally {
			graphics.dispose();
		}
		return cleanImage;
	}

	private Format detectFormat(byte[] input) {
		if (input.length >= 3 && (input[0] & 0xFF) == 0xFF
				&& (input[1] & 0xFF) == 0xD8 && (input[2] & 0xFF) == 0xFF) {
			return Format.JPEG;
		}
		if (input.length >= 8
				&& (input[0] & 0xFF) == 0x89
				&& input[1] == 'P' && input[2] == 'N' && input[3] == 'G'
				&& (input[4] & 0xFF) == 0x0D && (input[5] & 0xFF) == 0x0A
				&& (input[6] & 0xFF) == 0x1A && (input[7] & 0xFF) == 0x0A) {
			return Format.PNG;
		}
		if (input.length >= 12
				&& input[0] == 'R' && input[1] == 'I' && input[2] == 'F' && input[3] == 'F'
				&& input[8] == 'W' && input[9] == 'E' && input[10] == 'B' && input[11] == 'P') {
			return Format.WEBP;
		}
		throw new ImageProcessingException("Image content is not a supported JPEG, PNG, or WebP");
	}

	private enum Format {
		JPEG,
		PNG,
		WEBP
	}
}
