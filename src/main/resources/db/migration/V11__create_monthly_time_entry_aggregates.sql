CREATE TABLE employee_monthly_time_entry_aggregates (
  entry_month DATE NOT NULL,
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
  work_tag TEXT NOT NULL,
  entry_count BIGINT NOT NULL CHECK (entry_count > 0),
  total_milliseconds BIGINT NOT NULL CHECK (total_milliseconds >= 0),
  aggregated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (entry_month, employee_id, work_tag),
  CONSTRAINT employee_monthly_time_entry_aggregates_month_start_check
    CHECK (entry_month = date_trunc('month', entry_month::timestamp)::date)
);

CREATE INDEX employee_monthly_time_entry_aggregates_employee_month_idx
  ON employee_monthly_time_entry_aggregates (employee_id, entry_month);

CREATE TABLE employee_monthly_time_entry_aggregation_dirty_months (
  entry_month DATE PRIMARY KEY,
  requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT employee_monthly_time_entry_aggregation_dirty_months_month_start_check
    CHECK (entry_month = date_trunc('month', entry_month::timestamp)::date)
);

-- Populate the initial rollup during migration so the monthly series is available
-- immediately after deployment instead of waiting for the first scheduled run.
INSERT INTO employee_monthly_time_entry_aggregates (
  entry_month,
  employee_id,
  work_tag,
  entry_count,
  total_milliseconds,
  aggregated_at
)
SELECT
  document.entry_month,
  document.employee_id,
  COALESCE(entry.value ->> 'workTag', ''),
  COUNT(*),
  SUM(
    EXTRACT(
      EPOCH FROM (
        date_trunc('milliseconds', (entry.value ->> 'endTime')::timestamptz)
        - date_trunc('milliseconds', (entry.value ->> 'startTime')::timestamptz)
      )
    ) * 1000
  )::bigint,
  now()
FROM employee_monthly_time_entries AS document
CROSS JOIN LATERAL jsonb_array_elements(document.entries_json::jsonb) AS entry(value)
GROUP BY document.entry_month, document.employee_id, COALESCE(entry.value ->> 'workTag', '');
