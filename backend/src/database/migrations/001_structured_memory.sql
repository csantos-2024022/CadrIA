-- Las instalaciones antiguas ya tienen esta tabla. En una base de produccion
-- vacia, la creamos con el esquema legado minimo para que la misma migracion
-- pueda completar la conversion estructurada de forma idempotente.
CREATE TABLE IF NOT EXISTS memory_entries (
  id SERIAL PRIMARY KEY,
  content TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at TIMESTAMPTZ
);

ALTER TABLE memory_entries ADD COLUMN IF NOT EXISTS scope VARCHAR(100);
ALTER TABLE memory_entries ADD COLUMN IF NOT EXISTS key VARCHAR(120);
ALTER TABLE memory_entries ADD COLUMN IF NOT EXISTS normalized_key VARCHAR(120);
ALTER TABLE memory_entries ADD COLUMN IF NOT EXISTS value VARCHAR(1000);
ALTER TABLE memory_entries ADD COLUMN IF NOT EXISTS category VARCHAR(30);
ALTER TABLE memory_entries ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;

UPDATE memory_entries
SET scope = COALESCE(scope, 'default-installation'),
    key = COALESCE(key, 'recuerdo anterior ' || id),
    normalized_key = COALESCE(normalized_key, 'recuerdo anterior ' || id),
    value = COALESCE(value, content, ''),
    category = COALESCE(category, 'fact'),
    updated_at = COALESCE(updated_at, created_at, now())
WHERE scope IS NULL OR key IS NULL OR normalized_key IS NULL OR value IS NULL
   OR category IS NULL OR updated_at IS NULL;

ALTER TABLE memory_entries ALTER COLUMN content DROP NOT NULL;
ALTER TABLE memory_entries ALTER COLUMN scope SET DEFAULT 'default-installation';
ALTER TABLE memory_entries ALTER COLUMN scope SET NOT NULL;
ALTER TABLE memory_entries ALTER COLUMN key SET NOT NULL;
ALTER TABLE memory_entries ALTER COLUMN normalized_key SET NOT NULL;
ALTER TABLE memory_entries ALTER COLUMN value SET NOT NULL;
ALTER TABLE memory_entries ALTER COLUMN category SET DEFAULT 'fact';
ALTER TABLE memory_entries ALTER COLUMN category SET NOT NULL;
ALTER TABLE memory_entries ALTER COLUMN updated_at SET DEFAULT now();
ALTER TABLE memory_entries ALTER COLUMN updated_at SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS memory_entries_active_key_unique
  ON memory_entries (scope, normalized_key) WHERE deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS memory_entries_scope_updated_idx
  ON memory_entries (scope, updated_at DESC) WHERE deleted_at IS NULL;
