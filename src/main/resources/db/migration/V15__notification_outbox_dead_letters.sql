ALTER TABLE notification_outbox
  ADD COLUMN dead_lettered_at TIMESTAMPTZ;

DROP INDEX notification_outbox_pending_idx;

CREATE INDEX notification_outbox_pending_idx
  ON notification_outbox (next_attempt_at, created_at)
  WHERE published_at IS NULL AND dead_lettered_at IS NULL;

CREATE INDEX notification_outbox_dead_letter_idx
  ON notification_outbox (dead_lettered_at DESC)
  WHERE dead_lettered_at IS NOT NULL;

CREATE TABLE notification_outbox_admin_audit (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  outbox_id UUID NOT NULL REFERENCES notification_outbox(id),
  actor_subject TEXT NOT NULL,
  action VARCHAR(32) NOT NULL,
  reason VARCHAR(500) NOT NULL,
  request_id VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT notification_outbox_admin_audit_reason_check
    CHECK (char_length(btrim(reason)) BETWEEN 10 AND 500)
);

CREATE INDEX notification_outbox_admin_audit_outbox_created_idx
  ON notification_outbox_admin_audit (outbox_id, created_at DESC);
