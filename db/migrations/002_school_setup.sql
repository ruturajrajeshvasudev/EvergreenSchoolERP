-- School setup flow (MySQL 8). Run after 001_user_management.sql:
--   mysql -u root -p evergreen_school < db/migrations/002_school_setup.sql
--
-- Safe to run again. Nothing is dropped.

-- 1. The module that controls who may manage roles and responsibilities

INSERT INTO modules (module_key, module_name, status)
SELECT 'ROLE_MANAGEMENT', 'Roles and Responsibilities', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'ROLE_MANAGEMENT');


-- 2. A school can have each module only once
--
-- If this stops with "Duplicate entry", a school already has a module twice.
-- This shows which ones:
--
--   SELECT school_id, module_id, COUNT(*), GROUP_CONCAT(id)
--   FROM school_module_mapping GROUP BY school_id, module_id HAVING COUNT(*) > 1;
--
-- Before deleting an extra row, check that no role uses its ID in
-- role_module_mapping.school_module_mapping_id. Then run this file again.

SET @ddl = IF(
    EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'school_module_mapping'
          AND index_name = 'uk_school_module_mapping_school_module'
    ),
    'DO 0',
    'ALTER TABLE school_module_mapping ADD CONSTRAINT uk_school_module_mapping_school_module UNIQUE (school_id, module_id)'
);
PREPARE statement FROM @ddl;
EXECUTE statement;
DEALLOCATE PREPARE statement;


-- FOR EVERY NEW SCHOOL: record the modules it has purchased. Put in the
-- "id" returned by POST /api/v1/schools (the primary key), and list the purchased modules.
-- Include ROLE_MANAGEMENT and USER_MANAGEMENT if the school's main admin should
-- manage roles and users.
--
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT s.id, m.id, 'ACTIVE'
--   FROM schools s
--   INNER JOIN modules m
--       ON m.module_key IN ('ROLE_MANAGEMENT', 'USER_MANAGEMENT', 'STUDENT')
--   WHERE s.id = 14;


-- OPTIONAL: a role now has a module completely or not at all, so the column
-- role_module_mapping.access_level is no longer used. It does no harm. If your
-- table has it, you can remove it:
--
--   ALTER TABLE role_module_mapping DROP COLUMN access_level;
