-- HE-203: closing a ticket sets it RESOLVED and records when it was closed, so that a close after the
-- SLA deadline (BR9) can be told apart from one before it. Not a constraint on the status: the tests of
-- HE-202 set RESOLVED directly, without a closing time.
ALTER TABLE maintenance_tickets
    ADD COLUMN resolved_at TIMESTAMPTZ;
