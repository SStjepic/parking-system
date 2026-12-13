ALTER TABLE bank_customer ADD COLUMN first_name VARCHAR(100);
ALTER TABLE bank_customer ADD COLUMN last_name VARCHAR(100);
ALTER TABLE bank_customer ADD COLUMN jmbg_ciphertext VARCHAR(512);
ALTER TABLE bank_customer ADD COLUMN jmbg_hash VARCHAR(64);
ALTER TABLE bank_customer ADD COLUMN date_of_birth DATE;
ALTER TABLE bank_customer ADD COLUMN nationality VARCHAR(100);
ALTER TABLE bank_customer ADD COLUMN country VARCHAR(100);
ALTER TABLE bank_customer ADD COLUMN city VARCHAR(100);
ALTER TABLE bank_customer ADD COLUMN street VARCHAR(150);
ALTER TABLE bank_customer ADD COLUMN street_number VARCHAR(32);
ALTER TABLE bank_customer ADD COLUMN postal_code VARCHAR(20);
ALTER TABLE bank_customer ADD COLUMN phone_number VARCHAR(30);
ALTER TABLE bank_customer ADD COLUMN identification_document_type VARCHAR(24);
ALTER TABLE bank_customer ADD COLUMN identification_document_number_ciphertext VARCHAR(512);
ALTER TABLE bank_customer ADD COLUMN identification_document_expiry_date DATE;

CREATE UNIQUE INDEX uq_customer_jmbg_hash ON bank_customer(jmbg_hash);