CREATE TABLE merchant_integrations
(
    merchant_id               UUID                        NOT NULL,
    api_key_hash              VARCHAR(64),
    api_key_hint              VARCHAR(64),
    api_key_created_at        TIMESTAMP(6) WITH TIME ZONE,
    api_key_last_used_at      TIMESTAMP(6) WITH TIME ZONE,
    webhook_secret_enc        VARCHAR(512),
    webhook_secret_hint       VARCHAR(64),
    webhook_secret_created_at TIMESTAMP(6) WITH TIME ZONE,
    success_url               VARCHAR(2048),
    failed_url                VARCHAR(2048),
    error_url                 VARCHAR(2048),
    webhook_url               VARCHAR(2048),
    created_at                TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at                TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_merchant_integrations PRIMARY KEY (merchant_id)
);

ALTER TABLE merchant_integrations
    ADD CONSTRAINT uc_merchant_integrations_api_key_hash UNIQUE (api_key_hash);

