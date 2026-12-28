-- User management and employee HRMS (MySQL 8)
--
-- Take a backup first, then run this once before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/001_user_management.sql
--
-- Safe to run again, and safe to run after the application has started
-- (Hibernate's ddl-auto=update may already have added the columns).
-- Nothing is dropped.

DROP PROCEDURE IF EXISTS add_column_if_missing;
DROP PROCEDURE IF EXISTS copy_role_id_to_mapping;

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

-- The old users.role_id becomes the first row of user_role_mapping
CREATE PROCEDURE copy_role_id_to_mapping()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'users'
          AND column_name = 'role_id'
    ) THEN
        -- Rows that already exist are left as they are
        INSERT INTO user_role_mapping
            (user_id, role_id, status, created_by, created_at, modified_by, updated_at)
        SELECT u.id, r.id,
               IF(u.status = 'DELETED', 'INACTIVE', 'ACTIVE'),
               COALESCE(u.created_by, u.id), CURRENT_TIMESTAMP(6),
               NULL, CURRENT_TIMESTAMP(6)
        FROM users u
        INNER JOIN school_roles r
            ON r.id = u.role_id
            AND r.school_id = u.school_id
        LEFT JOIN user_role_mapping existing
            ON existing.user_id = u.id
            AND existing.role_id = r.id
        WHERE existing.id IS NULL;
    END IF;
END$$

DELIMITER ;


-- 1. Employee columns

CALL add_column_if_missing('users', 'gender', "VARCHAR(20) NOT NULL DEFAULT 'NOT_SPECIFIED'");
CALL add_column_if_missing('users', 'date_of_birth', 'DATE NULL');
CALL add_column_if_missing('users', 'address', 'VARCHAR(500) NULL');
CALL add_column_if_missing('users', 'employee_code', 'VARCHAR(50) NULL');
CALL add_column_if_missing('users', 'department', 'VARCHAR(100) NULL');
CALL add_column_if_missing('users', 'employment_type', 'VARCHAR(30) NULL');
CALL add_column_if_missing('users', 'joining_date', 'DATE NULL');
CALL add_column_if_missing('users', 'relieving_date', 'DATE NULL');
CALL add_column_if_missing('users', 'reporting_manager_id', 'BIGINT NULL');
CALL add_column_if_missing('users', 'employment_status', "VARCHAR(30) NULL DEFAULT 'ACTIVE'");
CALL add_column_if_missing('users', 'emergency_contact_name', 'VARCHAR(150) NULL');
CALL add_column_if_missing('users', 'emergency_contact_number', 'VARCHAR(20) NULL');


-- 2. Version of the login session, so that revoked access tokens stay revoked

CALL add_column_if_missing('refresh_tokens', 'session_version', 'BIGINT NOT NULL DEFAULT 0');


-- 3. Index for the user list of a school

SET @ddl = IF(
    EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'users'
          AND index_name = 'idx_users_school_id'
    ),
    'DO 0',
    'CREATE INDEX idx_users_school_id ON users (school_id, id)'
);
PREPARE statement FROM @ddl;
EXECUTE statement;
DEALLOCATE PREPARE statement;


-- 4. Roles of a user

CREATE TABLE IF NOT EXISTS user_role_mapping (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    user_id     BIGINT      NOT NULL,
    role_id     BIGINT      NOT NULL,
    status      VARCHAR(20) NOT NULL,
    created_by  BIGINT      NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    modified_by BIGINT      NULL,
    updated_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role_mapping_user_role (user_id, role_id)
);

CALL copy_role_id_to_mapping();


-- 5. The module that controls who may manage users

INSERT INTO modules (module_key, module_name, status)
SELECT 'USER_MANAGEMENT', 'User Management', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'USER_MANAGEMENT');

DROP PROCEDURE add_column_if_missing;
DROP PROCEDURE copy_role_id_to_mapping;


-- To let a school use the module, add it to the school, then select it for a
-- role with PUT /api/v1/school-roles/{roleId}/modules:
--
--   -- 14 is the id (primary key) of the school in the schools table
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'USER_MANAGEMENT';
--
-- users.role_id is no longer read. Once the roles in user_role_mapping look
-- right, it can be removed:
--
--   ALTER TABLE users DROP COLUMN role_id;
