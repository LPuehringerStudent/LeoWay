-- Email alerts (#120, F04). The target for EMAIL is the student's address (a secret like the Discord webhook, S01:
-- ciphertext only, never logged or returned).
ALTER TABLE alert_channel DROP CONSTRAINT alert_channel_kind_check;
ALTER TABLE alert_channel ADD CONSTRAINT alert_channel_kind_check CHECK (kind IN ('DISCORD', 'EMAIL'));
