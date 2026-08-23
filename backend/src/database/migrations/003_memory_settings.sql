CREATE TABLE IF NOT EXISTS assistant_settings (
  scope VARCHAR(100) PRIMARY KEY,
  memory_suggestions_enabled BOOLEAN NOT NULL DEFAULT false,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
