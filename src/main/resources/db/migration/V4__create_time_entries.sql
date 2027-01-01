CREATE TABLE IF NOT EXISTS time_entries (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  start_time TIMESTAMPTZ NOT NULL,
  end_time TIMESTAMPTZ NOT NULL,
  work_description TEXT NOT NULL,
  work_tag TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT time_entries_time_order_check CHECK (end_time > start_time),
  CONSTRAINT time_entries_description_not_blank_check CHECK (btrim(work_description) <> ''),
  CONSTRAINT time_entries_tag_not_blank_check CHECK (btrim(work_tag) <> '')
);
CREATE INDEX IF NOT EXISTS time_entries_employee_start_idx ON time_entries (employee_id, start_time DESC, id DESC);
CREATE INDEX IF NOT EXISTS time_entries_tag_start_idx ON time_entries (work_tag, start_time DESC, id DESC);
CREATE INDEX IF NOT EXISTS time_entries_employee_tag_start_idx ON time_entries (employee_id, work_tag, start_time DESC, id DESC);
