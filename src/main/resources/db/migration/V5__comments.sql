CREATE TABLE comments (
    id          UUID PRIMARY KEY,
    post_id     UUID          NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    author_name VARCHAR(60),
    body        TEXT          NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_comments_post_created ON comments (post_id, created_at);
CREATE INDEX idx_comments_created ON comments (created_at);
