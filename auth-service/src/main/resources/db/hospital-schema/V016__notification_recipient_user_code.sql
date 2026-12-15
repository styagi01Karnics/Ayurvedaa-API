-- notification-service: address notifications to a user by user code (e.g. RECEP001, doctor user code)
ALTER TABLE ${schema}.notifications ADD COLUMN IF NOT EXISTS recipient_user_code VARCHAR(50);
CREATE INDEX IF NOT EXISTS idx_notifications_recipient_user_code ON ${schema}.notifications (recipient_user_code);
