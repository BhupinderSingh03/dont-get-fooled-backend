-- Readable URLs: /posts/how-fake-kyc-calls-empty-your-account instead of /posts/<uuid>.
-- Filled in for existing posts at start-up; old /posts/<uuid> links redirect to the new address.
ALTER TABLE posts ADD COLUMN slug VARCHAR(120);
CREATE UNIQUE INDEX idx_posts_slug ON posts (slug);
