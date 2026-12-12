package com.venuelookup.venues.pricing;

import java.math.BigDecimal;

public record PricingEstimate(
		BigDecimal base,
		BigDecimal cleaning,
		BigDecimal service,
		BigDecimal discount,
		BigDecimal total) {
}
