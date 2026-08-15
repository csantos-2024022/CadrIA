-- Esquema inicial de CadrIA (V0.3)
-- Solo lo mínimo necesario para arrancar: memoria explícita.
-- Se amplía por versión, según el roadmap del documento (sección 9 y 14).

CREATE TABLE IF NOT EXISTS memory_entries (
  id SERIAL PRIMARY KEY,
  content TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  -- Borrado suave: permite "olvidar" sin perder auditoría, y cumple
  -- con la regla de la sección 9 ("la memoria tendrá... borrado y corrección").
  deleted_at TIMESTAMPTZ
);