-- notification-service: per-user read receipts for notifications (matches NotificationRead entity)
CREATE TABLE IF NOT EXISTS ${schema}.notification_reads (
    id               UUID PRIMARY KEY,
    created_at       TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    updated_at       TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    is_deleted       BOOLEAN NOT NULL DEFAULT FALSE,
    notification_id  UUID NOT NULL,
    user_id          UUID NOT NULL,
    read_at          TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    CONSTRAINT uk_notification_reads UNIQUE (notification_id, user_id)
);
