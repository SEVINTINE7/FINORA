-- T79 Support chat: free-text messages from both sides, and a 6-month retention clock for closed requests.

-- When a request was closed. CLOSED requests are erased 6 months after this (SupportRetentionScheduler).
ALTER TABLE support_tickets
    ADD COLUMN closed_at DATETIME(6) NULL,
    ADD INDEX ix_support_tickets_closed (status, closed_at);

-- Requests closed before this column existed start their clock at their last update.
UPDATE support_tickets SET closed_at = updated_at WHERE status = 'CLOSED';

-- Who wrote each message. Every earlier row is a staff saved reply.
ALTER TABLE ticket_replies
    ADD COLUMN author_role ENUM('USER','STAFF') NOT NULL DEFAULT 'STAFF';
