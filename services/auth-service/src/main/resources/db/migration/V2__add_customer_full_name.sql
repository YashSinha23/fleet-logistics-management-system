ALTER TABLE users
    ADD COLUMN full_name VARCHAR(150),
    ADD CONSTRAINT ck_users_full_name_nonblank
        CHECK (full_name IS NULL OR full_name ~ '[^[:space:]]');
