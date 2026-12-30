-- Details of the modules, and the Super Admin role of every school (MySQL 8)
--
-- Take a backup first, then run this once, after 017 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/018_module_details_and_default_role.sql
--
-- 1. modules gets a description, and always_included for modules that every school needs.
--    The UI shows what is in this table. To hide a module, set its status to INACTIVE.
--    Never change a module_key: the backend uses it to decide who may do what.
-- 2. From now on the backend creates the role Super Admin together with a school. The
--    schools that do not have it yet get it here.
--
-- Safe to run again: texts and settings that were changed later are kept.

DROP PROCEDURE IF EXISTS add_column_if_missing;

DELIMITER $$

CREATE PROCEDURE add_column_if_missing(
    IN p_table VARCHAR(64), IN p_column VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = p_table
          AND column_name = p_column
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE ', p_table, ' ADD COLUMN ', p_column, ' ', p_definition);
        PREPARE statement FROM @ddl;
        EXECUTE statement;
        DEALLOCATE PREPARE statement;
    END IF;
END$$

DELIMITER ;


-- 1. The modules

CALL add_column_if_missing('modules', 'description', 'VARCHAR(255) NULL');
CALL add_column_if_missing('modules', 'always_included', 'TINYINT(1) NOT NULL DEFAULT 0');

UPDATE modules
SET always_included = module_key IN ('USER_MANAGEMENT', 'ROLE_MANAGEMENT'),
    description = CASE module_key
        WHEN 'STUDENT_MGMT' THEN 'Admissions, profiles and promotion'
        WHEN 'HRMS' THEN 'Staff leave, attendance and holidays'
        WHEN 'ATTENDANCE' THEN 'Daily attendance of students'
        WHEN 'FEE_MGMT' THEN 'Fee structures, payments and dues'
        WHEN 'COMMUNICATION' THEN 'Messages and notices'
        WHEN 'LIBRARY' THEN 'Books and lending'
        WHEN 'EXPENSE_MGMT' THEN 'Expenses of the school'
        WHEN 'USER_MANAGEMENT' THEN 'Accounts of teachers and staff'
        WHEN 'ROLE_MANAGEMENT' THEN 'What each role can use'
        WHEN 'ACADEMIC_MGMT' THEN 'Classes, sections and subjects'
        WHEN 'TIMETABLE_MGMT' THEN 'Periods and class timetables'
        WHEN 'EXAMINATION' THEN 'Exams, marks and report cards'
        ELSE ''
    END
WHERE description IS NULL;


-- 2. The role

INSERT INTO school_roles
    (school_id, role_name, status, created_by, created_at, modified_by, updated_at)
SELECT s.id, 'Super Admin', 'ACTIVE', u.id, CURRENT_TIMESTAMP(6), u.id, CURRENT_TIMESTAMP(6)
FROM schools s
INNER JOIN users u
    ON u.username = 'root' AND u.school_id IS NULL
WHERE NOT EXISTS (
    SELECT 1 FROM school_roles r
    WHERE r.school_id = s.id AND r.role_name = 'Super Admin'
);

DROP PROCEDURE add_column_if_missing;

SELECT 'The module details and the Super Admin roles are ready' AS result;
