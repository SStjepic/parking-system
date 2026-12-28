CREATE TABLE session_reminders (
    id                 UUID PRIMARY KEY,
    session_id         UUID                     NOT NULL,
    end_time_snapshot  TIMESTAMP WITH TIME ZONE NOT NULL,
    status             VARCHAR(16)              NOT NULL,
    attempts           INTEGER                  NOT NULL DEFAULT 0,
    due_at             TIMESTAMP WITH TIME ZONE NOT NULL,
    next_attempt_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    last_error         VARCHAR(100),
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    sent_at            TIMESTAMP WITH TIME ZONE,
    version            BIGINT                   NOT NULL,
    CONSTRAINT fk_session_reminders_session FOREIGN KEY (session_id) REFERENCES parking_sessions (id),
    CONSTRAINT uq_session_reminders_end UNIQUE (session_id, end_time_snapshot),
    CONSTRAINT ck_session_reminders_status CHECK (status IN ('PENDING', 'SENT', 'STALE')),
    CONSTRAINT ck_session_reminders_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_session_reminders_sent CHECK (
        (status = 'SENT' AND sent_at IS NOT NULL)
        OR (status <> 'SENT' AND sent_at IS NULL))
);
CREATE INDEX ix_session_reminders_due ON session_reminders (status, due_at, next_attempt_at);