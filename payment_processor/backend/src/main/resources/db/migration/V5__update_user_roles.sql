ALTER TABLE psp_users
    DROP CONSTRAINT ck_psp_users_role;

UPDATE psp_users
SET role = 'MERCHANT'
WHERE role = 'CLIENT';

ALTER TABLE psp_users
    ADD CONSTRAINT ck_psp_users_role
        CHECK (role IN ('SUPER_ADMIN', 'MERCHANT'));