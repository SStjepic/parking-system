ALTER TABLE psp_audit_event DROP CONSTRAINT ck_psp_audit_event_action;

ALTER TABLE psp_audit_event
    ADD CONSTRAINT ck_psp_audit_event_action
    CHECK (action IN ('LOGIN_SUCCESS', 'LOGIN_FAILURE', 'ACCOUNT_LOCKED', 'LOGOUT',
                      'MERCHANT_CREATION_REQUESTED', 'MERCHANT_CREATED', 'PASSWORD_CHANGED',
                      'PAYMENT_METHOD_CONFIGURED', 'PAYMENT_METHOD_ACTIVATED',
                      'PAYMENT_METHOD_DEACTIVATED'));