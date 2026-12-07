-- notification-service: allow notifications addressed only by user code (recipient_user_id may be null)
ALTER TABLE ${schema}.notifications ALTER COLUMN recipient_user_id DROP NOT NULL;
