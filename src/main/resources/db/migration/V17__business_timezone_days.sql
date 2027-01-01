-- Attendance days and monthly rollups were derived from UTC dates. Rebuild them on the
-- organization's calendar (app.ui.timezone). Work entries keep their exact start and end times.
INSERT INTO employee_attendance (
  employee_id, attendance_date, check_in_at, check_out_at,
  total_worked_milliseconds, work_entry_count, source
)
SELECT
  entry.employee_id,
  (entry.start_time AT TIME ZONE '${businessTimezone}')::date,
  MIN(entry.start_time),
  MAX(entry.end_time),
  SUM(EXTRACT(EPOCH FROM (entry.end_time - entry.start_time)) * 1000)::bigint,
  COUNT(*),
  CASE WHEN bool_or(attendance.source = 'LEGACY_DERIVED')
    THEN 'LEGACY_DERIVED' ELSE 'WORK_ENTRY_DERIVED' END
FROM employee_work_entries AS entry
JOIN employee_attendance AS attendance ON attendance.id = entry.attendance_id
GROUP BY entry.employee_id, (entry.start_time AT TIME ZONE '${businessTimezone}')::date
ON CONFLICT (employee_id, attendance_date) DO UPDATE SET
  check_in_at = EXCLUDED.check_in_at,
  check_out_at = EXCLUDED.check_out_at,
  total_worked_milliseconds = EXCLUDED.total_worked_milliseconds,
  work_entry_count = EXCLUDED.work_entry_count,
  source = EXCLUDED.source,
  updated_at = now();

UPDATE employee_work_entries AS entry
SET attendance_id = attendance.id
FROM employee_attendance AS attendance
WHERE attendance.employee_id = entry.employee_id
  AND attendance.attendance_date = (entry.start_time AT TIME ZONE '${businessTimezone}')::date
  AND entry.attendance_id <> attendance.id;

DELETE FROM employee_attendance AS attendance
WHERE NOT EXISTS (
  SELECT 1 FROM employee_work_entries AS entry WHERE entry.attendance_id = attendance.id
);

-- Queue every month for a rebuild; until the job runs, queued months are read from the entries.
INSERT INTO employee_monthly_time_entry_aggregation_dirty_months (entry_month)
SELECT DISTINCT entry_month FROM employee_monthly_time_entry_aggregates
UNION
SELECT DISTINCT date_trunc('month', start_time AT TIME ZONE '${businessTimezone}')::date
FROM employee_work_entries
ON CONFLICT (entry_month) DO UPDATE SET requested_at = now();
