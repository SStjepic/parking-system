CREATE TABLE users (
    id                    UUID PRIMARY KEY,
    email                 VARCHAR(254)             NOT NULL,
    password_hash         VARCHAR(100)             NOT NULL,
    failed_login_attempts INT                      NOT NULL DEFAULT 0,
    locked_until          TIMESTAMP WITH TIME ZONE,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_failed_login_attempts CHECK (failed_login_attempts >= 0)
);

CREATE TABLE audit_event (
    id            UUID PRIMARY KEY,
    actor_user_id UUID,
    actor_email   VARCHAR(254),
    action        VARCHAR(30)              NOT NULL,
    ip_address    VARCHAR(45),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_audit_event_actor_user FOREIGN KEY (actor_user_id) REFERENCES users (id),
    CONSTRAINT ck_audit_event_action CHECK (action IN ('REGISTER', 'LOGIN_SUCCESS', 'LOGIN_FAILURE', 'ACCOUNT_LOCKED', 'LOGOUT'))
);

CREATE INDEX ix_audit_event_actor_user_id ON audit_event (actor_user_id);
