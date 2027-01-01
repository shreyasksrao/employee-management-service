ALTER TABLE employee_leaves
  ADD COLUMN approval_status VARCHAR(16) NOT NULL DEFAULT 'APPROVED',
  ADD COLUMN submitted_by_employee_id UUID REFERENCES employees(id) ON DELETE SET NULL,
  ADD COLUMN approver_employee_id UUID REFERENCES employees(id) ON DELETE SET NULL,
  ADD COLUMN submitted_at TIMESTAMPTZ,
  ADD COLUMN reviewed_by_employee_id UUID REFERENCES employees(id) ON DELETE SET NULL,
  ADD COLUMN reviewed_at TIMESTAMPTZ,
  ADD COLUMN review_comment TEXT;

UPDATE employee_leaves
SET submitted_by_employee_id = employee_id,
    submitted_at = created_at,
    reviewed_at = created_at
WHERE submitted_at IS NULL;

ALTER TABLE employee_leaves
  ALTER COLUMN approval_status SET DEFAULT 'PENDING',
  ADD CONSTRAINT employee_leaves_approval_status_check
    CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'));

CREATE INDEX employee_leaves_approver_status_submitted_idx
  ON employee_leaves (approver_employee_id, approval_status, submitted_at DESC);

ALTER TABLE expenses
  ADD COLUMN approval_status VARCHAR(16) NOT NULL DEFAULT 'APPROVED',
  ADD COLUMN submitted_by_employee_id UUID REFERENCES employees(id) ON DELETE SET NULL,
  ADD COLUMN approver_employee_id UUID REFERENCES employees(id) ON DELETE SET NULL,
  ADD COLUMN submitted_at TIMESTAMPTZ,
  ADD COLUMN reviewed_by_employee_id UUID REFERENCES employees(id) ON DELETE SET NULL,
  ADD COLUMN reviewed_at TIMESTAMPTZ,
  ADD COLUMN review_comment TEXT;

UPDATE expenses
SET submitted_by_employee_id = employee_id,
    submitted_at = created_at,
    reviewed_at = created_at
WHERE submitted_at IS NULL;

ALTER TABLE expenses
  ALTER COLUMN approval_status SET DEFAULT 'PENDING',
  ADD CONSTRAINT expenses_approval_status_check
    CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'));

CREATE INDEX expenses_approver_status_submitted_idx
  ON expenses (approver_employee_id, approval_status, submitted_at DESC);

CREATE TABLE approval_history (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  resource_type VARCHAR(16) NOT NULL CHECK (resource_type IN ('LEAVE', 'EXPENSE')),
  resource_id UUID NOT NULL,
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  actor_employee_id UUID REFERENCES employees(id) ON DELETE SET NULL,
  from_status VARCHAR(16) CHECK (from_status IS NULL OR from_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
  to_status VARCHAR(16) NOT NULL CHECK (to_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
  comment TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX approval_history_resource_idx
  ON approval_history (resource_type, resource_id, created_at DESC, id DESC);

INSERT INTO approval_history (resource_type, resource_id, employee_id, from_status, to_status, comment, created_at)
SELECT 'LEAVE', id, employee_id, NULL, 'APPROVED', 'Existing leave migrated as approved.', created_at
FROM employee_leaves;

INSERT INTO approval_history (resource_type, resource_id, employee_id, from_status, to_status, comment, created_at)
SELECT 'EXPENSE', id, employee_id, NULL, 'APPROVED', 'Existing expense migrated as approved.', created_at
FROM expenses;

CREATE TABLE employee_notifications (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  recipient_employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
  notification_type VARCHAR(48) NOT NULL,
  title VARCHAR(160) NOT NULL CHECK (btrim(title) <> ''),
  message VARCHAR(500) NOT NULL CHECK (btrim(message) <> ''),
  resource_type VARCHAR(16) CHECK (resource_type IS NULL OR resource_type IN ('LEAVE', 'EXPENSE')),
  resource_id UUID,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  read_at TIMESTAMPTZ
);

CREATE INDEX employee_notifications_recipient_unread_created_idx
  ON employee_notifications (recipient_employee_id, read_at, created_at DESC, id DESC);
