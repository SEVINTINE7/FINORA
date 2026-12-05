-- T80.9 / D87: monthly advice refresh, earlier versions and the "advice ready" notice.
-- A refreshed MONTHLY row keeps its body and rating; monthly_delivery = NULL stops delivery, replaced_at marks it
-- as an earlier version the user can still read (rows retired by V29 keep replaced_at NULL and stay hidden).
ALTER TABLE advice
    ADD COLUMN replaced_at DATETIME(6) NULL;
CREATE INDEX ix_advice_replaced ON advice (user_id, month, kind, replaced_at);

-- The month whose "advice is ready" Home pop-up was last shown (YYYY-MM), so it appears once per user and month.
ALTER TABLE users
    ADD COLUMN advice_notice_month CHAR(7) NULL;

ALTER TABLE alert_events
    MODIFY COLUMN type ENUM('BUDGET_NEAR','BUDGET_OVER','BILL_DUE','GOAL_DATE_NEAR','ADVICE_READY') NOT NULL;
