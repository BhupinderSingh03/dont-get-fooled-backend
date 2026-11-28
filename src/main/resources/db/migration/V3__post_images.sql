-- One optional image per post, stored in Postgres so no extra storage service is needed.
-- Images are resized and re-encoded to JPEG on upload, so each is roughly 50-200 KB.
ALTER TABLE posts ADD COLUMN has_image BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE post_images (
    post_id      UUID PRIMARY KEY REFERENCES posts (id) ON DELETE CASCADE,
    content_type VARCHAR(50)  NOT NULL,
    data         BYTEA        NOT NULL,
    width        INTEGER      NOT NULL,
    height       INTEGER      NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL
);
