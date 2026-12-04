-- T80.1 / D85 / D86 AI coach V2.
-- Completed months get MONTHLY advice; the current month gets one CHECKIN from the 15th.
ALTER TABLE advice
    ADD COLUMN kind ENUM('MONTHLY','CHECKIN') NOT NULL DEFAULT 'MONTHLY',
    ADD COLUMN data_through DATE NULL,
    ADD COLUMN focus JSON NULL;

-- Frozen-advice fix for existing rows: monthly advice stored before its month ended (Asia/Colombo, UTC+05:30)
-- is kept for history and export but is no longer delivered, so the completed month gets full-month advice.
UPDATE advice SET monthly_delivery = NULL
WHERE monthly_delivery = TRUE
  AND created_at < DATE_SUB(DATE_ADD(STR_TO_DATE(CONCAT(month, '-01'), '%Y-%m-%d'), INTERVAL 1 MONTH),
                            INTERVAL 330 MINUTE);
UPDATE advice SET data_through = LAST_DAY(STR_TO_DATE(CONCAT(month, '-01'), '%Y-%m-%d'))
WHERE monthly_delivery = TRUE;

ALTER TABLE advice
    DROP INDEX uq_advice_monthly_delivery,
    ADD CONSTRAINT uq_advice_monthly_delivery UNIQUE (user_id, month, focus_key, kind, monthly_delivery);

ALTER TABLE advice_generation_leases
    ADD COLUMN kind ENUM('MONTHLY','CHECKIN') NOT NULL DEFAULT 'MONTHLY',
    DROP PRIMARY KEY,
    ADD PRIMARY KEY (user_id, month, focus_key, kind);

-- T80.6: one event per failed section (NULL = the whole reply).
ALTER TABLE advice_verification_events
    ADD COLUMN section VARCHAR(40) NULL;
