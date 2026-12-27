CREATE TABLE parking_zones (
    id                UUID PRIMARY KEY,
    name              VARCHAR(100) NOT NULL,
    type              VARCHAR(10)  NOT NULL,
    address           VARCHAR(200),
    active            BOOLEAN      NOT NULL,
    min_duration_min  INT          NOT NULL,
    max_duration_min  INT          NOT NULL,
    charging_from     TIME         NOT NULL,
    charging_to       TIME         NOT NULL,
    charging_days     VARCHAR(62)  NOT NULL,
    extension_allowed BOOLEAN      NOT NULL,
    max_extensions    INT          NOT NULL,
    CONSTRAINT uq_parking_zones_name UNIQUE (name),
    CONSTRAINT ck_parking_zones_type CHECK (type IN ('ZONE', 'LOCATION')),
    CONSTRAINT ck_parking_zones_min_duration CHECK (min_duration_min >= 60 AND min_duration_min % 60 = 0),
    CONSTRAINT ck_parking_zones_max_duration CHECK (max_duration_min >= min_duration_min AND max_duration_min % 60 = 0),
    CONSTRAINT ck_parking_zones_charging_hours CHECK (charging_from < charging_to),
    CONSTRAINT ck_parking_zones_charging_days CHECK (charging_days <> ''),
    CONSTRAINT ck_parking_zones_extensions CHECK (
        (extension_allowed AND max_extensions > 0) OR (NOT extension_allowed AND max_extensions = 0))
);

CREATE TABLE tariffs (
    id                      UUID PRIMARY KEY,
    zone_id                 UUID          NOT NULL,
    valid_from              DATE,
    valid_to                DATE,
    days_of_week            VARCHAR(62)   NOT NULL,
    time_from               TIME          NOT NULL,
    time_to                 TIME          NOT NULL,
    price_per_hour_amount   NUMERIC(19,2) NOT NULL,
    price_per_hour_currency VARCHAR(3)    NOT NULL,
    CONSTRAINT fk_tariffs_zone FOREIGN KEY (zone_id) REFERENCES parking_zones (id),
    CONSTRAINT ck_tariffs_amount CHECK (price_per_hour_amount > 0),
    CONSTRAINT ck_tariffs_window CHECK (time_from < time_to),
    CONSTRAINT ck_tariffs_validity CHECK (valid_from IS NULL OR valid_to IS NULL OR valid_from <= valid_to),
    CONSTRAINT ck_tariffs_days CHECK (days_of_week <> '')
);

CREATE INDEX ix_tariffs_zone_id ON tariffs (zone_id);

-- Seed zones (read-only, no administration). Tariff windows of one zone never overlap and stay in daytime (ADR 0012).
INSERT INTO parking_zones (id, name, type, address, active, min_duration_min, max_duration_min,
                           charging_from, charging_to, charging_days, extension_allowed, max_extensions)
VALUES ('a0000000-0000-4000-8000-000000000001', 'Crvena zona', 'ZONE', NULL, TRUE, 60, 60,
        TIME '07:00', TIME '21:00', 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY', FALSE, 0),
       ('a0000000-0000-4000-8000-000000000002', 'Žuta zona', 'ZONE', NULL, TRUE, 60, 120,
        TIME '07:00', TIME '21:00', 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY', TRUE, 1),
       ('a0000000-0000-4000-8000-000000000003', 'Zelena zona', 'ZONE', NULL, TRUE, 60, 180,
        TIME '07:00', TIME '21:00', 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY', TRUE, 2),
       ('a0000000-0000-4000-8000-000000000004', 'Garaža Centar', 'LOCATION', 'Bulevar oslobođenja 100, Novi Sad', TRUE, 60, 720,
        TIME '06:00', TIME '23:00', 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY,SUNDAY', TRUE, 3);

INSERT INTO tariffs (id, zone_id, valid_from, valid_to, days_of_week, time_from, time_to,
                     price_per_hour_amount, price_per_hour_currency)
VALUES ('b0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001', NULL, NULL,
        'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY', TIME '07:00', TIME '21:00', 150.00, 'RSD'),
       ('b0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000002', NULL, NULL,
        'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY', TIME '07:00', TIME '21:00', 120.00, 'RSD'),
       ('b0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000003', NULL, NULL,
        'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY', TIME '07:00', TIME '18:00', 100.00, 'RSD'),
       ('b0000000-0000-4000-8000-000000000004', 'a0000000-0000-4000-8000-000000000003', NULL, NULL,
        'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY', TIME '18:00', TIME '21:00', 70.00, 'RSD'),
       ('b0000000-0000-4000-8000-000000000005', 'a0000000-0000-4000-8000-000000000004', NULL, NULL,
        'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY', TIME '06:00', TIME '23:00', 90.00, 'RSD'),
       ('b0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000004', NULL, NULL,
        'SATURDAY,SUNDAY', TIME '06:00', TIME '23:00', 60.00, 'RSD');
