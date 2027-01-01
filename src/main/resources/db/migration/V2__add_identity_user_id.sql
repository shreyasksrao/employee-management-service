ALTER TABLE employees ADD COLUMN IF NOT EXISTS identity_user_id TEXT;
CREATE UNIQUE INDEX IF NOT EXISTS employees_identity_user_id_key ON employees (identity_user_id) WHERE identity_user_id IS NOT NULL;
