-- Changes from the audit: old login tokens and faster lists (MySQL 8)
--
-- Run this after 011. Before or after starting the new version, both work:
--   mysql -u root -p evergreen_school < db/migrations/012_audit.sql
--
-- It adds refresh_tokens.previous_token_hash and rotated_at with one index, to notice when
-- an old login token is used again, and one index to find the payments of some days. The
-- new columns are empty for the logins that are there already. No other value changes.
-- Safe to run again.

DROP PROCEDURE IF EXISTS add_audit_changes;

DELIMITER $$

CREATE PROCEDURE add_audit_changes()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'refresh_tokens' AND column_name = 'previous_token_hash'
    ) THEN
        ALTER TABLE refresh_tokens
            ADD COLUMN previous_token_hash VARCHAR(64) NULL;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'refresh_tokens' AND column_name = 'rotated_at'
    ) THEN
        ALTER TABLE refresh_tokens
            ADD COLUMN rotated_at DATETIME(6) NULL;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'refresh_tokens' AND index_name = 'idx_refresh_tokens_previous'
    ) THEN
        ALTER TABLE refresh_tokens
            ADD INDEX idx_refresh_tokens_previous (previous_token_hash);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'fee_payments' AND index_name = 'idx_fee_payments_school_date'
    ) THEN
        ALTER TABLE fee_payments
            ADD INDEX idx_fee_payments_school_date (school_id, payment_date, receipt_number);
    END IF;
END$$

DELIMITER ;

CALL add_audit_changes();
DROP PROCEDURE add_audit_changes;

SELECT 'refresh_tokens is ready' AS result, COUNT(*) AS logins FROM refresh_tokens;
