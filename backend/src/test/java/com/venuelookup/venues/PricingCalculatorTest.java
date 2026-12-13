package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.venuelookup.venues.entity.PricingUnit;
import com.venuelookup.venues.pricing.PricingCalculator;
import com.venuelookup.venues.pricing.PricingEstimate;

class PricingCalculatorTest {

	@Test
	void matchesFrontendHourlyGoldenVector() {
		PricingEstimate estimate = PricingCalculator.estimate(
				new BigDecimal("180"), PricingUnit.HOUR, new BigDecimal("10"));

		assertEstimate(estimate, "720", "85", "58", "72", "791");
	}

	@Test
	void matchesFrontendDailyGoldenVector() {
		PricingEstimate estimate = PricingCalculator.estimate(
				new BigDecimal("1250"), PricingUnit.DAY, BigDecimal.ZERO);

		assertEstimate(estimate, "1250", "85", "100", "0", "1435");
	}

	@Test
	void estimatesBookingWithFractionalHoursAndRoundsDepositLikeFrontend() {
		PricingEstimate estimate = PricingCalculator.estimate(
				new BigDecimal("180"), PricingUnit.HOUR, new BigDecimal("10"), new BigDecimal("1.5"));

		assertEstimate(estimate, "270", "85", "22", "27", "350");
		assertEquals(new BigDecimal("88"), PricingCalculator.estimateDeposit(estimate.total()));
	}

	@Test
	void hourlyBookingDurationHasOneHourMinimumAndDailyRateDoesNotDependOnHours() {
		PricingEstimate shortHourly = PricingCalculator.estimate(
				new BigDecimal("180"), PricingUnit.HOUR, BigDecimal.ZERO, new BigDecimal("0.5"));
		PricingEstimate daily = PricingCalculator.estimate(
				new BigDecimal("1250"), PricingUnit.DAY, BigDecimal.ZERO, new BigDecimal("2.5"));

		assertEstimate(shortHourly, "180", "85", "14", "0", "279");
		assertEstimate(daily, "1250", "85", "100", "0", "1435");
	}

	@Test
	void roundsEachPercentageComponentLikeMathRound() {
		PricingEstimate estimate = PricingCalculator.estimate(
				new BigDecimal("101"), PricingUnit.HOUR, new BigDecimal("12.5"));

		assertEstimate(estimate, "404", "85", "32", "51", "470");
	}

	@Test
	void rejectsInvalidPricingInputs() {
		assertThrows(IllegalArgumentException.class,
				() -> PricingCalculator.estimate(BigDecimal.ZERO, PricingUnit.DAY, BigDecimal.ZERO));
		assertThrows(IllegalArgumentException.class,
				() -> PricingCalculator.estimate(BigDecimal.ONE, PricingUnit.DAY, new BigDecimal("100.01")));
	}

	private void assertEstimate(
			PricingEstimate estimate, String base, String cleaning, String service, String discount, String total) {
		assertEquals(new BigDecimal(base), estimate.base());
		assertEquals(new BigDecimal(cleaning), estimate.cleaning());
		assertEquals(new BigDecimal(service), estimate.service());
		assertEquals(new BigDecimal(discount), estimate.discount());
		assertEquals(new BigDecimal(total), estimate.total());
	}
}
