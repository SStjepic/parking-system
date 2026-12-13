ALTER TABLE bank_transaction ADD COLUMN ips_reference VARCHAR(22);
ALTER TABLE bank_transaction ADD COLUMN ips_payload VARCHAR(1024);
ALTER TABLE bank_transaction ADD COLUMN ips_customer_id UUID REFERENCES bank_customer(id);
ALTER TABLE bank_transaction ADD COLUMN ips_request_id VARCHAR(100);
ALTER TABLE bank_transaction ADD CONSTRAINT uq_ips_reference UNIQUE (ips_reference);
ALTER TABLE bank_transaction ADD CONSTRAINT uq_ips_customer_request UNIQUE (ips_customer_id, ips_request_id);
