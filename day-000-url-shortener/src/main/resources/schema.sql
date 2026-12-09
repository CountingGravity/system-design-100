-- TODO (step 2): create the urls table and an ID sequence.
-- Think about: primary key, column types and lengths, NOT NULL, expiry.
-- Use IF NOT EXISTS so restarting the app doesn't fail.
SELECT 1;

CREATE TABLE IF NOT EXISTS URL_SHORTENER (code VARCHAR(32) PRIMARY KEY ,
                            version BIGINT NOT NULL DEFAULT 0,
                            long_url varchar(2048) NOT NULL ,
                            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                            expires_at TIMESTAMPTZ);

CREATE SEQUENCE IF NOT EXISTS url_id_seq;