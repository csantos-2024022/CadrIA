-- Esquema base para instalaciones nuevas. Las existentes usan migrations/.

CREATE TABLE IF NOT EXISTS memory_entries (
  id SERIAL PRIMARY KEY,
  scope VARCHAR(100) NOT NULL DEFAULT 'default-installation',
  key VARCHAR(120) NOT NULL,
  normalized_key VARCHAR(120) NOT NULL,
  value VARCHAR(1000) NOT NULL,
  category VARCHAR(30) NOT NULL DEFAULT 'general',
  content TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX IF NOT EXISTS memory_entries_active_key_unique
  ON memory_entries (scope, normalized_key) WHERE deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS memory_entries_scope_updated_idx
  ON memory_entries (scope, updated_at DESC) WHERE deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS assistant_settings (
  scope VARCHAR(100) PRIMARY KEY,
  memory_suggestions_enabled BOOLEAN NOT NULL DEFAULT false,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
