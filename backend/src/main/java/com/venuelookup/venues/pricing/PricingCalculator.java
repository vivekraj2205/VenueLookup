package com.venuelookup.venues.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.venuelookup.venues.entity.PricingUnit;

public final class PricingCalculator {

	private static final BigDecimal HOURLY_BOOKING_HOURS = new BigDecimal("4");
	private static final BigDecimal CLEANING_FEE = new BigDecimal("85");
	private static final BigDecimal SERVICE_RATE = new BigDecimal("0.08");
	private static final BigDecimal PERCENTAGE_BASE = new BigDecimal("100");
	private static final BigDecimal DEPOSIT_RATE = new BigDecimal("0.25");

	private PricingCalculator() {
	}

	public static PricingEstimate estimate(BigDecimal price, PricingUnit pricingUnit, BigDecimal discountPercent) {
		return estimate(price, pricingUnit, discountPercent, HOURLY_BOOKING_HOURS);
	}

	public static PricingEstimate estimate(
			BigDecimal price,
			PricingUnit pricingUnit,
			BigDecimal discountPercent,
			BigDecimal durationHours) {
		if (price == null || price.signum() <= 0) {
			throw new IllegalArgumentException("Venue price must be positive");
		}
		if (pricingUnit == null) {
			throw new IllegalArgumentException("Pricing unit is required");
		}
		if (durationHours == null || durationHours.signum() <= 0) {
			throw new IllegalArgumentException("Booking duration must be positive");
		}
		if (discountPercent == null || discountPercent.signum() < 0
				|| discountPercent.compareTo(PERCENTAGE_BASE) > 0) {
			throw new IllegalArgumentException("Discount must be between 0 and 100");
		}

		BigDecimal base = pricingUnit == PricingUnit.DAY
				? price
				: roundToWholeCurrency(price.multiply(durationHours.max(BigDecimal.ONE)));
		BigDecimal service = roundToWholeCurrency(base.multiply(SERVICE_RATE));
		BigDecimal discount = roundToWholeCurrency(base.multiply(discountPercent).divide(PERCENTAGE_BASE));
		BigDecimal total = base.add(CLEANING_FEE).add(service).subtract(discount);
		return new PricingEstimate(base, CLEANING_FEE, service, discount, total);
	}

	private static BigDecimal roundToWholeCurrency(BigDecimal amount) {
		return amount.setScale(0, RoundingMode.HALF_UP);
	}

	public static BigDecimal estimateDeposit(BigDecimal total) {
		if (total == null || total.signum() < 0) {
			throw new IllegalArgumentException("Booking total must be non-negative");
		}
		return roundToWholeCurrency(total.multiply(DEPOSIT_RATE));
	}
}
