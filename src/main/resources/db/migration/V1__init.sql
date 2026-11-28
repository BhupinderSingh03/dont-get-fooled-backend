CREATE TABLE posts (
    id              UUID PRIMARY KEY,
    title           VARCHAR(200)  NOT NULL,
    category        VARCHAR(40)   NOT NULL,
    claim_label     VARCHAR(20)   NOT NULL,
    language        VARCHAR(10)   NOT NULL,
    the_trick       TEXT          NOT NULL,
    why_it_works    TEXT          NOT NULL,
    writer_badge    VARCHAR(100),
    status          VARCHAR(30)   NOT NULL,
    review_notes    TEXT,
    summary         TEXT,
    helped_count    INTEGER       NOT NULL DEFAULT 0,
    seen_too_count  INTEGER       NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at    TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_posts_status_category ON posts (status, category);
CREATE INDEX idx_posts_published_at ON posts (published_at);

CREATE TABLE post_protection_steps (
    post_id     UUID          NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    position    INTEGER       NOT NULL,
    step        TEXT          NOT NULL,
    PRIMARY KEY (post_id, position)
);

CREATE TABLE post_evidence_links (
    post_id     UUID          NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    position    INTEGER       NOT NULL,
    url         VARCHAR(1000) NOT NULL,
    PRIMARY KEY (post_id, position)
);

CREATE TABLE post_card_points (
    post_id     UUID          NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    position    INTEGER       NOT NULL,
    point       TEXT          NOT NULL,
    PRIMARY KEY (post_id, position)
);
