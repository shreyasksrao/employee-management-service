CREATE TABLE IF NOT EXISTS expenses (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  expense_date DATE NOT NULL,
  amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
  currency VARCHAR(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
  description TEXT NOT NULL CHECK (btrim(description) <> ''),
  expense_tag TEXT NOT NULL CHECK (btrim(expense_tag) <> ''),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS expenses_employee_date_idx ON expenses (employee_id, expense_date DESC, id DESC);
CREATE INDEX IF NOT EXISTS expenses_tag_date_idx ON expenses (expense_tag, expense_date DESC, id DESC);
CREATE INDEX IF NOT EXISTS expenses_date_idx ON expenses (expense_date DESC, id DESC);
