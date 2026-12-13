ALTER TABLE bank_employee
    ADD COLUMN first_name VARCHAR(100);

ALTER TABLE bank_employee
    ADD COLUMN last_name VARCHAR(100);

ALTER TABLE bank_employee
    ADD COLUMN jmbg_ciphertext VARCHAR(512);

ALTER TABLE bank_employee
    ADD COLUMN jmbg_hash VARCHAR(64);

ALTER TABLE bank_employee
    ADD COLUMN date_of_birth DATE;

ALTER TABLE bank_employee
    ADD COLUMN nationality VARCHAR(100);

ALTER TABLE bank_employee
    ADD COLUMN country VARCHAR(100);

ALTER TABLE bank_employee
    ADD COLUMN city VARCHAR(100);

ALTER TABLE bank_employee
    ADD COLUMN street VARCHAR(150);

ALTER TABLE bank_employee
    ADD COLUMN street_number VARCHAR(32);

ALTER TABLE bank_employee
    ADD COLUMN postal_code VARCHAR(20);

ALTER TABLE bank_employee
    ADD COLUMN phone_number VARCHAR(30);

ALTER TABLE bank_employee
    ADD COLUMN identification_document_type VARCHAR(24);

ALTER TABLE bank_employee
    ADD COLUMN identification_document_number_ciphertext VARCHAR(512);

ALTER TABLE bank_employee
    ADD COLUMN identification_document_expiry_date DATE;

ALTER TABLE bank_employee
    ADD CONSTRAINT uq_employee_jmbg_hash UNIQUE (jmbg_hash);

ALTER TABLE bank_employee
    ADD CONSTRAINT chk_employee_jmbg_hash_length CHECK (jmbg_hash IS NULL OR LENGTH(jmbg_hash) = 64);