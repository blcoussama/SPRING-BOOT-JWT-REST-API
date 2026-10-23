-- Schéma initial du cabinet médical (géré par Flyway ; Hibernate ne fait que valider).

CREATE TABLE users (
    id            BIGSERIAL    PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    first_name    VARCHAR(100) NOT NULL,
    last_name     VARCHAR(100) NOT NULL,
    phone         VARCHAR(20),
    role          VARCHAR(20)  NOT NULL,
    token_version INTEGER      NOT NULL DEFAULT 0,
    created_at    TIMESTAMP(6) NOT NULL,
    last_login_at TIMESTAMP(6),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_role CHECK (role IN ('PATIENT', 'DOCTOR', 'ADMIN'))
);

CREATE TABLE patient (
    id         BIGSERIAL    PRIMARY KEY,
    user_id    BIGINT       NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_patient_user UNIQUE (user_id),
    CONSTRAINT fk_patient_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE doctor (
    id         BIGSERIAL    PRIMARY KEY,
    user_id    BIGINT       NOT NULL,
    specialty  VARCHAR(150),
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_doctor_user UNIQUE (user_id),
    CONSTRAINT fk_doctor_user FOREIGN KEY (user_id) REFERENCES users (id)
);

-- Plages hebdomadaires de consultation d'un médecin
CREATE TABLE timeslot (
    id          BIGSERIAL    PRIMARY KEY,
    doctor_id   BIGINT       NOT NULL,
    day_of_week VARCHAR(20)  NOT NULL,
    start_time  TIME(6)      NOT NULL,
    end_time    TIME(6)      NOT NULL,
    created_at  TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_timeslot_doctor FOREIGN KEY (doctor_id) REFERENCES doctor (id),
    CONSTRAINT uk_doctor_day_starttime UNIQUE (doctor_id, day_of_week, start_time),
    CONSTRAINT ck_timeslot_range CHECK (start_time < end_time),
    CONSTRAINT ck_timeslot_day CHECK (day_of_week IN
        ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'))
);

CREATE TABLE appointment (
    id                  BIGSERIAL    PRIMARY KEY,
    patient_id          BIGINT       NOT NULL,
    doctor_id           BIGINT       NOT NULL,
    date_time           TIMESTAMP(6) NOT NULL,
    reason              VARCHAR(500),
    status              VARCHAR(20)  NOT NULL,
    cancelled_by        VARCHAR(20),
    cancellation_reason TEXT,
    created_at          TIMESTAMP(6) NOT NULL,
    updated_at          TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_appointment_patient FOREIGN KEY (patient_id) REFERENCES patient (id),
    CONSTRAINT fk_appointment_doctor FOREIGN KEY (doctor_id) REFERENCES doctor (id),
    CONSTRAINT ck_appointment_status CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED')),
    CONSTRAINT ck_appointment_cancelled_by CHECK (cancelled_by IS NULL OR cancelled_by IN ('PATIENT', 'DOCTOR', 'ADMIN'))
);

-- Une heure ne peut être réservée qu'une fois par médecin (et par patient) parmi les rendez-vous
-- non annulés : un rendez-vous annulé libère l'heure. Ces index partiels garantissent la règle
-- même en cas de réservations simultanées.
CREATE UNIQUE INDEX uk_appointment_doctor_datetime_active
    ON appointment (doctor_id, date_time) WHERE status <> 'CANCELLED';
CREATE UNIQUE INDEX uk_appointment_patient_datetime_active
    ON appointment (patient_id, date_time) WHERE status <> 'CANCELLED';

CREATE INDEX idx_appointment_patient ON appointment (patient_id, date_time);
CREATE INDEX idx_appointment_date_time ON appointment (date_time);
CREATE INDEX idx_timeslot_doctor ON timeslot (doctor_id);
