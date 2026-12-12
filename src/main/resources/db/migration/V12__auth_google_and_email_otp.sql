ALTER TABLE tbl_users
    ADD COLUMN auth_version INT NOT NULL DEFAULT 0;

CREATE TABLE auth_email_otps (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(190) NOT NULL,
    purpose VARCHAR(24) NOT NULL,
    code_hash VARCHAR(100) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_auth_email_otp_email_purpose UNIQUE (email, purpose)
);
