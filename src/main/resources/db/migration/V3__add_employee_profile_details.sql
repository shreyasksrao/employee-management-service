ALTER TABLE employees
  ADD COLUMN IF NOT EXISTS skill_tags JSONB NOT NULL DEFAULT '[]'::jsonb,
  ADD COLUMN IF NOT EXISTS emergency_contact_name TEXT,
  ADD COLUMN IF NOT EXISTS emergency_contact_phone TEXT,
  ADD COLUMN IF NOT EXISTS emergency_contact_relationship TEXT;
ALTER TABLE employees DROP CONSTRAINT IF EXISTS employees_skill_tags_array_check;
ALTER TABLE employees ADD CONSTRAINT employees_skill_tags_array_check CHECK (jsonb_typeof(skill_tags) = 'array');
ALTER TABLE employees DROP CONSTRAINT IF EXISTS employees_emergency_contact_complete_check;
ALTER TABLE employees ADD CONSTRAINT employees_emergency_contact_complete_check CHECK (
  (emergency_contact_name IS NULL AND emergency_contact_phone IS NULL AND emergency_contact_relationship IS NULL)
  OR (emergency_contact_name IS NOT NULL AND emergency_contact_phone IS NOT NULL AND emergency_contact_relationship IS NOT NULL
      AND btrim(emergency_contact_name) <> '' AND btrim(emergency_contact_phone) <> '' AND btrim(emergency_contact_relationship) <> '')
);
