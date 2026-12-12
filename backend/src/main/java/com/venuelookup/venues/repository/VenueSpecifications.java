package com.venuelookup.venues.repository;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.jpa.domain.Specification;

import com.venuelookup.venues.entity.Venue;
import com.venuelookup.venues.entity.VenueAmenity;
import com.venuelookup.venues.entity.VenueStatus;
import com.venuelookup.venues.service.VenueSearchCriteria;

public final class VenueSpecifications {

	private VenueSpecifications() {
	}

	public static Specification<Venue> matching(VenueSearchCriteria criteria) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			predicates.add(builder.equal(root.get("status"), VenueStatus.APPROVED));
			if (criteria.city() != null) {
				predicates.add(builder.equal(
						builder.lower(root.get("city")), criteria.city().toLowerCase(java.util.Locale.ROOT)));
			}
			if (criteria.event() != null) {
				predicates.add(root.joinSet("eventTypes", JoinType.INNER).in(criteria.event()));
				query.distinct(true);
			}
			if (criteria.guests() != null) {
				predicates.add(builder.greaterThanOrEqualTo(root.get("capacity"), criteria.guests()));
			}
			if (criteria.budget() != null) {
				predicates.add(builder.lessThanOrEqualTo(root.get("estimatedBookingCost"), criteria.budget()));
			}
			if (criteria.indoor() != null) {
				predicates.add(builder.equal(root.get("indoor"), criteria.indoor()));
			}
			for (var amenity : criteria.amenities()) {
				Subquery<Integer> subquery = query.subquery(Integer.class);
				var amenityRoot = subquery.from(VenueAmenity.class);
				subquery.select(builder.literal(1))
						.where(
								builder.equal(amenityRoot.get("venue"), root),
								builder.equal(amenityRoot.get("amenityName"), amenity.label()));
				predicates.add(builder.exists(subquery));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}
}
