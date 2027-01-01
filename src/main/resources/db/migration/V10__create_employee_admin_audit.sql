CREATE TABLE employee_admin_audit (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  employee_id UUID NOT NULL,
  actor_subject TEXT NOT NULL,
  action TEXT NOT NULL,
  reason TEXT NOT NULL,
  changed_fields JSONB NOT NULL,
  request_id VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT employee_admin_audit_reason_check
    CHECK (char_length(btrim(reason)) BETWEEN 10 AND 500),
  CONSTRAINT employee_admin_audit_changed_fields_check
    CHECK (jsonb_typeof(changed_fields) = 'array')
);

CREATE INDEX employee_admin_audit_employee_created_idx
  ON employee_admin_audit (employee_id, created_at DESC);
