CREATE TABLE vehicles (
    id            UUID PRIMARY KEY,
    user_id       UUID                     NOT NULL,
    license_plate VARCHAR(12)              NOT NULL,
    name          VARCHAR(50),
    deleted       BOOLEAN                  NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_vehicles_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uq_vehicles_user_plate UNIQUE (user_id, license_plate),
    CONSTRAINT ck_vehicles_plate_length CHECK (char_length(license_plate) BETWEEN 2 AND 12)
);
