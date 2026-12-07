CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(320) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_users_email_not_blank CHECK (BTRIM(email) <> ''),
    CONSTRAINT ck_users_display_name_not_blank CHECK (BTRIM(display_name) <> '')
);

CREATE UNIQUE INDEX uq_users_email_lower ON users (LOWER(email));

CREATE TABLE venue_owner_profiles (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    business_name VARCHAR(160) NOT NULL,
    phone_number VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_venue_owner_profiles_user UNIQUE (user_id),
    CONSTRAINT fk_venue_owner_profiles_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_venue_owner_profiles_business_name_not_blank
        CHECK (BTRIM(business_name) <> '')
);

CREATE TABLE venues (
    id UUID PRIMARY KEY,
    owner_profile_id UUID NOT NULL,
    name VARCHAR(160) NOT NULL,
    venue_type VARCHAR(80) NOT NULL,
    street_address VARCHAR(512) NOT NULL,
    city VARCHAR(100) NOT NULL,
    state_code VARCHAR(2) NOT NULL,
    description VARCHAR(4000) NOT NULL,
    pricing_unit VARCHAR(10) NOT NULL,
    price NUMERIC(12, 2) NOT NULL,
    discount_percent NUMERIC(5, 2) NOT NULL DEFAULT 0,
    capacity INTEGER NOT NULL,
    indoor BOOLEAN NOT NULL,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_venues_owner_profile
        FOREIGN KEY (owner_profile_id) REFERENCES venue_owner_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT ck_venues_name_not_blank CHECK (BTRIM(name) <> ''),
    CONSTRAINT ck_venues_state_code CHECK (state_code ~ '^[A-Z]{2}$'),
    CONSTRAINT ck_venues_pricing_unit CHECK (pricing_unit IN ('HOUR', 'DAY')),
    CONSTRAINT ck_venues_price_positive CHECK (price > 0),
    CONSTRAINT ck_venues_discount_range CHECK (discount_percent >= 0 AND discount_percent <= 100),
    CONSTRAINT ck_venues_capacity_positive CHECK (capacity > 0),
    CONSTRAINT ck_venues_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);

CREATE INDEX ix_venues_owner_profile_id ON venues (owner_profile_id);
CREATE INDEX ix_venues_status_city ON venues (status, LOWER(city));

CREATE TABLE venue_amenities (
    id UUID PRIMARY KEY,
    venue_id UUID NOT NULL,
    amenity_name VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_venue_amenities_venue
        FOREIGN KEY (venue_id) REFERENCES venues (id) ON DELETE CASCADE,
    CONSTRAINT ck_venue_amenities_name_not_blank CHECK (BTRIM(amenity_name) <> '')
);

CREATE UNIQUE INDEX uq_venue_amenities_venue_name
    ON venue_amenities (venue_id, LOWER(amenity_name));
CREATE INDEX ix_venue_amenities_name ON venue_amenities (LOWER(amenity_name));

CREATE TABLE venue_images (
    id UUID PRIMARY KEY,
    venue_id UUID NOT NULL,
    image_url VARCHAR(2048) NOT NULL,
    alt_text VARCHAR(255) NOT NULL,
    display_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_venue_images_venue
        FOREIGN KEY (venue_id) REFERENCES venues (id) ON DELETE CASCADE,
    CONSTRAINT uq_venue_images_venue_order UNIQUE (venue_id, display_order),
    CONSTRAINT ck_venue_images_url_not_blank CHECK (BTRIM(image_url) <> ''),
    CONSTRAINT ck_venue_images_order_nonnegative CHECK (display_order >= 0)
);

CREATE TABLE booking_requests (
    id UUID PRIMARY KEY,
    venue_id UUID NOT NULL,
    customer_user_id UUID NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    booking_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    guest_count INTEGER NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    estimated_total NUMERIC(12, 2) NOT NULL,
    estimated_deposit NUMERIC(12, 2) NOT NULL DEFAULT 0,
    request_message VARCHAR(2000) NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_booking_requests_venue
        FOREIGN KEY (venue_id) REFERENCES venues (id) ON DELETE RESTRICT,
    CONSTRAINT fk_booking_requests_customer
        FOREIGN KEY (customer_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_booking_requests_event_not_blank CHECK (BTRIM(event_type) <> ''),
    CONSTRAINT ck_booking_requests_time_range CHECK (end_time > start_time),
    CONSTRAINT ck_booking_requests_guest_count_positive CHECK (guest_count > 0),
    CONSTRAINT ck_booking_requests_status
        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED', 'COMPLETED')),
    CONSTRAINT ck_booking_requests_estimated_total_positive CHECK (estimated_total > 0),
    CONSTRAINT ck_booking_requests_estimated_deposit_range
        CHECK (estimated_deposit >= 0 AND estimated_deposit <= estimated_total)
);

CREATE INDEX ix_booking_requests_venue_status_date
    ON booking_requests (venue_id, status, booking_date);
CREATE INDEX ix_booking_requests_customer_created
    ON booking_requests (customer_user_id, created_at DESC);
