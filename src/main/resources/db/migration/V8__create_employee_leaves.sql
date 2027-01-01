CREATE TABLE IF NOT EXISTS employee_leaves (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  start_date DATE NOT NULL,
  end_date DATE NOT NULL,
  leave_type TEXT NOT NULL,
  reason TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT employee_leaves_date_order_check CHECK (end_date >= start_date),
  CONSTRAINT employee_leaves_type_not_blank_check CHECK (btrim(leave_type) <> ''),
  CONSTRAINT employee_leaves_reason_not_blank_check CHECK (btrim(reason) <> '')
);

CREATE INDEX IF NOT EXISTS employee_leaves_employee_dates_idx
  ON employee_leaves (employee_id, start_date, end_date);
