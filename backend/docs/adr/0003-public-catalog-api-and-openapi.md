# ADR 0003: Public catalog query contract

- Status: Accepted
- Date: 2026-12-13

## Context

The React client filters approved venues by city, event support, capacity, estimated total, space type, and all required amenities. Public reads must not reveal unapproved listings or trigger one SQL query per returned venue.

## Decision

Expose only approved listings from the public search and detail endpoints. City filtering is case-insensitive exact match so the existing `(status, LOWER(city))` index is usable. Amenities use an all-required interpretation. Page numbering is zero-based, defaults to 20 items, and is capped at 50. Recommended results are deterministic: verified first, then newest creation time, then UUID ascending. Price sorting uses a Hibernate SQL formula equivalent to `PricingCalculator`; rating sort is a creation-time fallback because rating data does not exist. Expose rating as null and review count as zero.

Batch amenities and images for each result page and batch-load event collections; the integration test enforces a fixed upper bound on SQL statements. The city/status index is checked with `EXPLAIN (ANALYZE, BUFFERS)` against selectively seeded PostgreSQL data. Search sorting by computed estimate is intentionally not indexed: there is no stored estimate to index and the current catalog is small.

Add springdoc `springdoc-openapi-starter-webmvc-ui` 3.2.1 to generate OpenAPI/Swagger UI; this version is documented as compatible with Spring Boot 4. Use the HTTP bearer scheme for authenticated endpoints. Explicitly permit the OpenAPI and Swagger UI routes so new developers can inspect the contract; business endpoints remain protected by default except the health, auth, and public venue routes.

## Consequences

Exact city matching is narrower than the frontend's local substring match; callers should send the full city name. Pagination metadata is explicit. Public API responses use DTOs and do not expose owner IDs or storage keys. Swagger UI/API docs are public, but management and future owner endpoints remain authenticated.
