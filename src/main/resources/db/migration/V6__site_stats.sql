-- Aggregated, privacy-friendly site statistics. No IP addresses or cookies are stored.
CREATE TABLE page_views_daily (
    day   DATE         NOT NULL,
    path  VARCHAR(300) NOT NULL,
    views INTEGER      NOT NULL,
    PRIMARY KEY (day, path)
);

-- One row per (day, visitor). The hash mixes in a secret and the date, so it cannot be
-- turned back into an IP and the same person gets a different hash every day.
-- Rows older than a few days are deleted by the daily summary job.
CREATE TABLE visitors_daily (
    day          DATE     NOT NULL,
    visitor_hash CHAR(64) NOT NULL,
    PRIMARY KEY (day, visitor_hash)
);

-- Where visitors arrived from (Google, other sites, or direct/apps), counted per day.
CREATE TABLE sources_daily (
    day    DATE        NOT NULL,
    source VARCHAR(40) NOT NULL,
    views  INTEGER     NOT NULL,
    PRIMARY KEY (day, source)
);

-- Makes sure each day's summary is sent exactly once, even with restarts or sleeping instances.
CREATE TABLE daily_summaries (
    day     DATE PRIMARY KEY,
    sent_at TIMESTAMP WITH TIME ZONE NOT NULL
);
