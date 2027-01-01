CREATE TABLE employee_feedback_requests (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  manager_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  reviewer_employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
  category VARCHAR(48) NOT NULL CHECK (btrim(category) <> ''),
  subject VARCHAR(160) NOT NULL CHECK (btrim(subject) <> ''),
  prompt TEXT NOT NULL CHECK (btrim(prompt) <> '' AND length(prompt) <= 2000),
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
    CHECK (status IN ('PENDING', 'COMPLETED')),
  response_message TEXT
    CHECK (response_message IS NULL OR (btrim(response_message) <> '' AND length(response_message) <= 4000)),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  submitted_at TIMESTAMPTZ,
  CONSTRAINT employee_feedback_not_self CHECK (employee_id <> reviewer_employee_id),
  CONSTRAINT employee_feedback_response_state_check CHECK (
    (status = 'PENDING' AND response_message IS NULL AND submitted_at IS NULL)
    OR (status = 'COMPLETED' AND response_message IS NOT NULL AND submitted_at IS NOT NULL)
  )
);

CREATE INDEX employee_feedback_employee_status_created_idx
  ON employee_feedback_requests (employee_id, status, created_at DESC, id DESC);

CREATE INDEX employee_feedback_manager_created_idx
  ON employee_feedback_requests (manager_id, created_at DESC, id DESC);

CREATE INDEX employee_feedback_reviewer_status_created_idx
  ON employee_feedback_requests (reviewer_employee_id, status, created_at DESC, id DESC);
