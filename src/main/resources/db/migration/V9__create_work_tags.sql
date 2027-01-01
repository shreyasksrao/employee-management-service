CREATE TABLE IF NOT EXISTS work_tags (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  name TEXT NOT NULL UNIQUE,
  description TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT work_tags_name_not_blank_check CHECK (btrim(name) <> '')
);

INSERT INTO work_tags (name)
SELECT DISTINCT lower(btrim(work_tag))
FROM time_entries
WHERE work_tag IS NOT NULL AND btrim(work_tag) <> ''
ON CONFLICT (name) DO NOTHING;

INSERT INTO work_tags (name)
SELECT DISTINCT lower(btrim(entry->>'workTag'))
FROM employee_monthly_time_entries,
  jsonb_array_elements(entries_json::jsonb) AS entry
WHERE entry->>'workTag' IS NOT NULL AND btrim(entry->>'workTag') <> ''
ON CONFLICT (name) DO NOTHING;
