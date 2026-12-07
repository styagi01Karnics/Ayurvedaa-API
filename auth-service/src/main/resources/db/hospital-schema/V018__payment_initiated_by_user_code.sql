-- PayU initiator user code for user-code based Kafka notifications.

ALTER TABLE ${schema}.payments
    ADD COLUMN IF NOT EXISTS initiated_by_user_code VARCHAR(50);
