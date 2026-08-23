UPDATE memory_entries SET category = 'general' WHERE category = 'fact';
ALTER TABLE memory_entries ALTER COLUMN category SET DEFAULT 'general';
