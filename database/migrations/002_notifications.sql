CREATE TABLE IF NOT EXISTS notifications (
  id SERIAL PRIMARY KEY,
  package_name TEXT NOT NULL,
  app_label TEXT,
  title TEXT,
  body TEXT,
  posted_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_notifications_posted_at ON notifications (posted_at DESC);
