-- Durable, single-owner backend state used by the Node.js service.
BEGIN;
CREATE TABLE IF NOT EXISTS dhanno_brain_state (
  singleton BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (singleton),
  payload JSONB NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO dhanno_brain_state (singleton, payload)
VALUES (TRUE, '{"memories":[],"auditLogs":[],"approvals":[]}'::jsonb)
ON CONFLICT (singleton) DO NOTHING;
COMMIT;
