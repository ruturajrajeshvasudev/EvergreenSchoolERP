-- Temporary passwords (MySQL 8)
--
-- Take a backup first, then run this once, after 018 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/019_temporary_password.sql
--
-- users.must_change_password is 1 while the password was set by somebody else. The person
-- then has to choose an own one before they can do anything. Everybody who has an account
-- already keeps their password: they start with 0.
--
-- Safe to run again.

DROP PROCEDURE IF EXISTS add_must_change_password;

DELIMITER $$

CREATE PROCEDURE add_must_change_password()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'users'
          AND column_name = 'must_change_password'
    ) THEN
        ALTER TABLE users ADD COLUMN must_change_password TINYINT(1) NOT NULL DEFAULT 0;
    END IF;
END$$

DELIMITER ;

CALL add_must_change_password();

DROP PROCEDURE add_must_change_password;

SELECT 'Temporary passwords are ready' AS result;
