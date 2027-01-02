-- Optional, operator-computed relevance cache. Never an eligibility or verified-fact source.
-- A row is returned only for an approved listing whose exact bounded public text still hashes
-- to text_sha256 and whose model/pooling/tokenization revision matches the browser.
CREATE TABLE venue_search_embeddings (
    venue_id UUID PRIMARY KEY REFERENCES venues(id) ON DELETE CASCADE,
    model_key VARCHAR(64) NOT NULL CHECK (model_key = 'minilm-l6-v2-q8-128-i8-v1'),
    text_sha256 CHAR(64) NOT NULL CHECK (text_sha256 ~ '^[a-f0-9]{64}$'),
    vector_i8 BYTEA NOT NULL CHECK (octet_length(vector_i8) = 384),
    computed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
-- Withdrawn/unapproved listings cannot retain derived public text in the active cache.
-- Text updates also invalidate their old vector even if the same row is later reapproved.
CREATE FUNCTION invalidate_venue_search_embedding() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status <> 'APPROVED' OR
       (OLD.venue_type, LEFT(OLD.description, 1000))
       IS DISTINCT FROM (NEW.venue_type, LEFT(NEW.description, 1000)) THEN
        DELETE FROM venue_search_embeddings WHERE venue_id = NEW.id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invalidate_venue_search_embedding_after_update
AFTER UPDATE OF status, venue_type, description ON venues
FOR EACH ROW EXECUTE FUNCTION invalidate_venue_search_embedding();
