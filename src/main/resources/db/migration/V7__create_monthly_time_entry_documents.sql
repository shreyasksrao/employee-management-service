CREATE TABLE IF NOT EXISTS employee_monthly_time_entries (
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  entry_month DATE NOT NULL,
  entries_json TEXT NOT NULL DEFAULT '[]',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (employee_id, entry_month),
  CONSTRAINT employee_monthly_time_entries_json_array_check
    CHECK (jsonb_typeof(entries_json::jsonb) = 'array')
);

INSERT INTO employee_monthly_time_entries (
  employee_id,
  entry_month,
  entries_json,
  created_at,
  updated_at
)
SELECT
  employee_id,
  date_trunc('month', start_time AT TIME ZONE 'UTC')::date,
  json_agg(
    json_build_object(
      'id', id,
      'employeeId', employee_id,
      'startTime', start_time,
      'endTime', end_time,
      'workDescription', work_description,
      'workTag', work_tag,
      'createdAt', created_at,
      'updatedAt', updated_at
    )
    ORDER BY start_time, id
  )::text,
  min(created_at),
  max(updated_at)
FROM time_entries
GROUP BY employee_id, date_trunc('month', start_time AT TIME ZONE 'UTC')::date
ON CONFLICT (employee_id, entry_month) DO NOTHING;

CREATE INDEX IF NOT EXISTS employee_monthly_time_entries_month_idx
  ON employee_monthly_time_entries (entry_month, employee_id);
