CREATE TABLE psp_users (
    id                    UUID PRIMARY KEY,
    email                 VARCHAR(254)             NOT NULL,
    password_hash         VARCHAR(100)             NOT NULL,
    role                  VARCHAR(32)              NOT NULL,
    mfa_secret_encrypted  BYTEA                    NOT NULL,
    failed_login_attempts INT                      NOT NULL DEFAULT 0,
    locked_until          TIMESTAMP WITH TIME ZONE,
    last_totp_step        BIGINT                   NOT NULL DEFAULT -1,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_psp_users_email UNIQUE (email),
    CONSTRAINT ck_psp_users_role CHECK (role IN ('SUPER_ADMIN', 'CLIENT')),
    CONSTRAINT ck_psp_users_failed_login_attempts CHECK (failed_login_attempts >= 0)
);

CREATE TABLE psp_audit_event (
    id            UUID PRIMARY KEY,
    actor_user_id UUID,
    actor_email   VARCHAR(254),
    action        VARCHAR(30)              NOT NULL,
    ip_address    VARCHAR(45),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_psp_audit_event_actor_user FOREIGN KEY (actor_user_id) REFERENCES psp_users (id),
    CONSTRAINT ck_psp_audit_event_action CHECK (action IN ('LOGIN_SUCCESS', 'LOGIN_FAILURE', 'ACCOUNT_LOCKED', 'LOGOUT'))
);

CREATE INDEX ix_psp_audit_event_actor_user_id ON psp_audit_event (actor_user_id);

CREATE TABLE SPRING_SESSION (
    PRIMARY_ID CHAR(36) NOT NULL,
    SESSION_ID CHAR(36) NOT NULL,
    CREATION_TIME BIGINT NOT NULL,
    LAST_ACCESS_TIME BIGINT NOT NULL,
    MAX_INACTIVE_INTERVAL INT NOT NULL,
    EXPIRY_TIME BIGINT NOT NULL,
    PRINCIPAL_NAME VARCHAR(100),
    CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID)
);

CREATE UNIQUE INDEX SPRING_SESSION_IX1 ON SPRING_SESSION (SESSION_ID);
CREATE INDEX SPRING_SESSION_IX2 ON SPRING_SESSION (EXPIRY_TIME);
CREATE INDEX SPRING_SESSION_IX3 ON SPRING_SESSION (PRINCIPAL_NAME);

CREATE TABLE SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36) NOT NULL,
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES BYTEA NOT NULL,
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK
        FOREIGN KEY (SESSION_PRIMARY_ID) REFERENCES SPRING_SESSION (PRIMARY_ID) ON DELETE CASCADE
);
