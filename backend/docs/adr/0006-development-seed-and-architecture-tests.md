# ADR 0006: Development seed and architecture checks

- Status: Accepted
- Date: 2026-12-13

## Context

Frontend integration needs realistic catalog records without making the static frontend depend on an incomplete API. The repository also needs an executable guard against controller/entity leakage and cross-feature repository coupling.

## Decision

Add a development-only `ApplicationRunner` under the `dev` Spring profile. It seeds the frontend's 14 venue records, recreates the three demo owner identities and moderation statuses, uses UUID IDs, and is idempotent by venue name/address. Demo account passwords are random and stored only as BCrypt hashes; they are not disclosed or usable as demo credentials. The dev administrator is the recorded reviewer for approved/rejected fixtures, and the rejected fixture receives an explicitly synthetic reason. Ratings/reviews remain null/zero. Existing frontend event compatibility rules are converted to explicit event-type rows, and sample Unsplash URLs are retained.

Add ArchUnit as a test-only dependency. Architecture tests prohibit controllers from depending on repositories or JPA entities, and prohibit the users and venues features from reaching into each other's repositories; cross-feature calls go through services.

## Consequences

Run the API with `SPRING_PROFILES_ACTIVE=dev` only for local development. No seeder bean is registered under `test` or `prod`, and startup under the default profile does not seed data. The seed fixture intentionally mirrors frontend sample data; update it alongside an intentional frontend fixture change and keep the field mapping in `docs/frontend-integration.md` current. Architecture checks are part of Maven `verify`.
