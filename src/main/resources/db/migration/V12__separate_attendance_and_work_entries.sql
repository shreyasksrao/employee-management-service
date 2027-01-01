CREATE TABLE employee_attendance (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  attendance_date DATE NOT NULL,
  check_in_at TIMESTAMPTZ NOT NULL,
  check_out_at TIMESTAMPTZ NOT NULL,
  total_worked_milliseconds BIGINT NOT NULL CHECK (total_worked_milliseconds >= 0),
  work_entry_count BIGINT NOT NULL CHECK (work_entry_count > 0),
  source VARCHAR(32) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT employee_attendance_time_order_check CHECK (check_out_at >= check_in_at),
  CONSTRAINT employee_attendance_source_check
    CHECK (source IN ('LEGACY_DERIVED', 'WORK_ENTRY_DERIVED')),
  CONSTRAINT employee_attendance_employee_date_unique UNIQUE (employee_id, attendance_date),
  CONSTRAINT employee_attendance_id_employee_unique UNIQUE (id, employee_id)
);

CREATE INDEX employee_attendance_date_employee_idx
  ON employee_attendance (attendance_date, employee_id);

CREATE TABLE employee_work_entries (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  attendance_id UUID NOT NULL,
  employee_id UUID NOT NULL,
  start_time TIMESTAMPTZ NOT NULL,
  end_time TIMESTAMPTZ NOT NULL,
  work_description TEXT NOT NULL,
  work_tag TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT employee_work_entries_time_order_check CHECK (end_time > start_time),
  CONSTRAINT employee_work_entries_description_not_blank_check
    CHECK (btrim(work_description) <> ''),
  CONSTRAINT employee_work_entries_tag_not_blank_check CHECK (btrim(work_tag) <> ''),
  CONSTRAINT employee_work_entries_attendance_fk
    FOREIGN KEY (attendance_id, employee_id)
    REFERENCES employee_attendance (id, employee_id)
    ON DELETE CASCADE
);

CREATE INDEX employee_work_entries_employee_start_idx
  ON employee_work_entries (employee_id, start_time DESC, id DESC);
CREATE INDEX employee_work_entries_tag_start_idx
  ON employee_work_entries (work_tag, start_time DESC, id DESC);
CREATE INDEX employee_work_entries_employee_tag_start_idx
  ON employee_work_entries (employee_id, work_tag, start_time DESC, id DESC);
CREATE INDEX employee_work_entries_overlap_idx
  ON employee_work_entries (employee_id, start_time, end_time);

-- Existing work intervals remain intact. Attendance is explicitly marked as
-- derived because historical work logs do not prove actual presence during gaps.
WITH expanded_entries AS (
  SELECT
    document.employee_id,
    (entry.value ->> 'id')::uuid AS id,
    (entry.value ->> 'startTime')::timestamptz AS start_time,
    (entry.value ->> 'endTime')::timestamptz AS end_time,
    entry.value ->> 'workDescription' AS work_description,
    entry.value ->> 'workTag' AS work_tag,
    NULLIF(entry.value ->> 'createdAt', '')::timestamptz AS created_at,
    NULLIF(entry.value ->> 'updatedAt', '')::timestamptz AS updated_at
  FROM employee_monthly_time_entries AS document
  CROSS JOIN LATERAL jsonb_array_elements(document.entries_json::jsonb) AS entry(value)
), attendance_days AS (
  SELECT
    employee_id,
    (start_time AT TIME ZONE 'UTC')::date AS attendance_date,
    MIN(start_time) AS check_in_at,
    MAX(end_time) AS check_out_at,
    SUM(EXTRACT(EPOCH FROM (end_time - start_time)) * 1000)::bigint
      AS total_worked_milliseconds,
    COUNT(*) AS work_entry_count,
    COALESCE(MIN(created_at), MIN(start_time)) AS created_at,
    COALESCE(MAX(updated_at), MAX(end_time)) AS updated_at
  FROM expanded_entries
  GROUP BY employee_id, (start_time AT TIME ZONE 'UTC')::date
)
INSERT INTO employee_attendance (
  employee_id,
  attendance_date,
  check_in_at,
  check_out_at,
  total_worked_milliseconds,
  work_entry_count,
  source,
  created_at,
  updated_at
)
SELECT
  employee_id,
  attendance_date,
  check_in_at,
  check_out_at,
  total_worked_milliseconds,
  work_entry_count,
  'LEGACY_DERIVED',
  created_at,
  updated_at
FROM attendance_days;

WITH expanded_entries AS (
  SELECT
    document.employee_id,
    (entry.value ->> 'id')::uuid AS id,
    (entry.value ->> 'startTime')::timestamptz AS start_time,
    (entry.value ->> 'endTime')::timestamptz AS end_time,
    entry.value ->> 'workDescription' AS work_description,
    entry.value ->> 'workTag' AS work_tag,
    NULLIF(entry.value ->> 'createdAt', '')::timestamptz AS created_at,
    NULLIF(entry.value ->> 'updatedAt', '')::timestamptz AS updated_at
  FROM employee_monthly_time_entries AS document
  CROSS JOIN LATERAL jsonb_array_elements(document.entries_json::jsonb) AS entry(value)
)
INSERT INTO employee_work_entries (
  id,
  attendance_id,
  employee_id,
  start_time,
  end_time,
  work_description,
  work_tag,
  created_at,
  updated_at
)
SELECT
  entry.id,
  attendance.id,
  entry.employee_id,
  entry.start_time,
  entry.end_time,
  COALESCE(entry.work_description, ''),
  COALESCE(entry.work_tag, ''),
  COALESCE(entry.created_at, entry.start_time),
  COALESCE(entry.updated_at, entry.end_time)
FROM expanded_entries AS entry
JOIN employee_attendance AS attendance
  ON attendance.employee_id = entry.employee_id
  AND attendance.attendance_date = (entry.start_time AT TIME ZONE 'UTC')::date;
