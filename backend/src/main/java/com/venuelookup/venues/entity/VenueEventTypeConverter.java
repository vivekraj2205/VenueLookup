package com.venuelookup.venues.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class VenueEventTypeConverter implements AttributeConverter<VenueEventType, String> {

	@Override
	public String convertToDatabaseColumn(VenueEventType eventType) {
		return eventType == null ? null : eventType.label();
	}

	@Override
	public VenueEventType convertToEntityAttribute(String eventType) {
		return eventType == null ? null : VenueEventType.fromLabel(eventType);
	}
}
