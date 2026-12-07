CREATE TABLE users (
                       id UUID PRIMARY KEY,
                       email VARCHAR(320) NOT NULL,
                       password_hash VARCHAR(255) NOT NULL,
                       role VARCHAR(20) NOT NULL DEFAULT 'CUSTOMER',
                       enabled BOOLEAN NOT NULL DEFAULT TRUE,
                       created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                       updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                       CONSTRAINT ck_users_email_nonblank
                           CHECK (btrim(email) <> ''),
                       CONSTRAINT ck_users_password_hash_nonblank
                           CHECK (btrim(password_hash) <> ''),
                       CONSTRAINT ck_users_role
                           CHECK (role IN ('CUSTOMER', 'DISPATCHER', 'ADMIN'))
);

CREATE UNIQUE INDEX uq_users_email_case_insensitive
    ON users (lower(email));