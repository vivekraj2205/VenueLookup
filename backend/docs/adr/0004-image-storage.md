# ADR 0004: Safe image processing and pluggable storage

- Status: Accepted
- Date: 2026-12-13

## Context

Venue photos need a development-friendly storage implementation, an S3-compatible seam, bounded upload costs, server-generated keys, and protection from misleading content types and EXIF location metadata.

## Decision

Define `ImageStoragePort` and implement local-filesystem and S3-compatible adapters. Local filesystem is the default; MinIO is an optional Docker Compose profile and creates the configured bucket during startup. Store opaque UUID-based keys, not client filenames. Only JPEG, PNG, and WebP magic signatures are accepted; uploads are capped at 10 MB and 25 megapixels, decoded, re-encoded to JPEG/PNG, and served through the API. Re-encoding a fresh pixel buffer strips embedded metadata including EXIF/GPS. Require nonblank alt text and limit each venue to 10 images.

Use the open-source Sejda WebP ImageIO reader because the JDK ImageIO implementation does not decode WebP. Use the AWS SDK v2 S3 client for S3-compatible operations; both dependencies are limited to the media adapter and image codec paths. Credentials and endpoint configuration are environment-driven. No production storage provider is selected in this milestone.

## Consequences

Processed WebP files are normalized to JPEG; PNG remains PNG. Transparent pixels in JPEG/WebP input are composited onto white. API-mediated image reads keep buckets private while supporting both adapters. Local files are ignored by Git. Storage writes are compensated on database save failure, but filesystem/object storage and PostgreSQL do not share a transaction; production deployments still need orphan cleanup/reconciliation.
