-- T74/D78: pending email change. Only a BCrypt hash of the code is stored; one pending change per user.
CREATE TABLE email_change_codes (
    user_id BIGINT PRIMARY KEY,
    new_email VARCHAR(254) NOT NULL,
    code_hash VARCHAR(100) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_email_code_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT ck_email_code_attempts CHECK (attempts BETWEEN 0 AND 4)
);

-- Hourly quota of email-change codes, kept apart so a confirm or lockout does not reset it.
CREATE TABLE email_change_issuances (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    issued_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_email_issuance_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX ix_email_issuance_user_time (user_id, issued_at)
);

-- Wrong current passwords on /me/password and /me/email (shared 5 per 15 minutes limit).
CREATE TABLE credential_failures (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    failed_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_credential_failure_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX ix_credential_failure_user_time (user_id, failed_at)
);
