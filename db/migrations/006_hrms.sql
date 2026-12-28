-- HRMS: staff leave and attendance (MySQL 8)
--
-- Take a backup first, then run this once, after 005 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/006_hrms.sql
--
-- The school_id columns hold schools.id, the primary key.
-- Safe to run again, and safe to run after the application has started.
-- Nothing is dropped except this script's own procedures.

DROP PROCEDURE IF EXISTS add_column_if_missing;
DROP PROCEDURE IF EXISTS add_index_if_missing;
DROP PROCEDURE IF EXISTS add_constraint_if_missing;
DROP PROCEDURE IF EXISTS check_school_ids_converted;

DELIMITER $$

-- Stops the script if 005 has not been run yet
CREATE PROCEDURE check_school_ids_converted()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'users'
          AND column_name = 'school_id'
          AND data_type = 'bigint'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Please run 005_school_primary_key.sql first. Nothing was changed.';
    END IF;
END$$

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

CREATE PROCEDURE add_index_if_missing(
    IN p_table VARCHAR(64), IN p_name VARCHAR(64), IN p_columns VARCHAR(255))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = p_table
          AND index_name = p_name
    ) THEN
        SET @ddl = CONCAT('CREATE INDEX ', p_name, ' ON ', p_table, ' (', p_columns, ')');
        PREPARE statement FROM @ddl;
        EXECUTE statement;
        DEALLOCATE PREPARE statement;
    END IF;
END$$

CREATE PROCEDURE add_constraint_if_missing(
    IN p_table VARCHAR(64), IN p_name VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = p_table
          AND constraint_name = p_name
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE ', p_table, ' ADD CONSTRAINT ', p_name, ' ', p_definition);
        PREPARE statement FROM @ddl;
        EXECUTE statement;
        DEALLOCATE PREPARE statement;
    END IF;
END$$

DELIMITER ;

CALL check_school_ids_converted();


-- 1. Employee columns, and an index to find the team of a manager

CALL add_column_if_missing('users', 'designation', 'VARCHAR(100) NULL');
CALL add_column_if_missing('users', 'staff_type', 'VARCHAR(20) NULL');
CALL add_index_if_missing('users', 'idx_users_reporting_manager', 'reporting_manager_id');


-- 2. Tables

-- One row per school. Without a row: Sunday off, leave year from April to March.

CREATE TABLE IF NOT EXISTS hrms_settings (
    school_id              BIGINT       NOT NULL,
    weekly_offs            VARCHAR(100) NOT NULL,
    leave_year_start_month TINYINT      NOT NULL,
    created_by             BIGINT       NOT NULL,
    created_at             DATETIME(6)  NOT NULL,
    modified_by            BIGINT       NULL,
    updated_at             DATETIME(6)  NOT NULL,
    PRIMARY KEY (school_id)
);

-- days_per_year:     empty means no limit
-- needs_hr_approval: HR approves after the manager, for example maternity
-- long_leave:        weekly offs and holidays inside the leave are counted too

CREATE TABLE IF NOT EXISTS leave_types (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    school_id         BIGINT        NOT NULL,
    type_name         VARCHAR(100)  NOT NULL,
    days_per_year     DECIMAL(4, 1) NULL,
    needs_hr_approval BOOLEAN       NOT NULL,
    long_leave        BOOLEAN       NOT NULL,
    paid              BOOLEAN       NOT NULL,
    status            VARCHAR(20)   NOT NULL,
    created_by        BIGINT        NOT NULL,
    created_at        DATETIME(6)   NOT NULL,
    modified_by       BIGINT        NULL,
    updated_at        DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_leave_types_school_name (school_id, type_name)
);

CREATE TABLE IF NOT EXISTS holidays (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    school_id    BIGINT       NOT NULL,
    holiday_date DATE         NOT NULL,
    holiday_name VARCHAR(100) NOT NULL,
    created_by   BIGINT       NOT NULL,
    created_at   DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_holidays_school_date (school_id, holiday_date)
);

-- status: PENDING_MANAGER, PENDING_HR, APPROVED, REJECTED or CANCELLED

CREATE TABLE IF NOT EXISTS leave_requests (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    school_id           BIGINT        NOT NULL,
    user_id             BIGINT        NOT NULL,
    leave_type_id       BIGINT        NOT NULL,
    start_date          DATE          NOT NULL,
    end_date            DATE          NOT NULL,
    half_day            BOOLEAN       NOT NULL,
    days                DECIMAL(4, 1) NOT NULL,
    reason              VARCHAR(500)  NOT NULL,
    needs_hr_approval   BOOLEAN       NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    manager_approved_by BIGINT        NULL,
    manager_approved_at DATETIME(6)   NULL,
    decided_by          BIGINT        NULL,
    decided_at          DATETIME(6)   NULL,
    decision_note       VARCHAR(500)  NULL,
    created_by          BIGINT        NOT NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    KEY idx_leave_requests_user_start (user_id, start_date),
    KEY idx_leave_requests_school_status (school_id, status, start_date)
);

-- status: PRESENT, ABSENT or HALF_DAY. Leave is not copied here.

CREATE TABLE IF NOT EXISTS staff_attendance (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    school_id       BIGINT      NOT NULL,
    user_id         BIGINT      NOT NULL,
    attendance_date DATE        NOT NULL,
    status          VARCHAR(20) NOT NULL,
    created_by      BIGINT      NOT NULL,
    created_at      DATETIME(6) NOT NULL,
    modified_by     BIGINT      NULL,
    updated_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_staff_attendance_user_date (user_id, attendance_date)
);


-- 3. Rules between the tables

CALL add_constraint_if_missing('hrms_settings', 'fk_hrms_settings_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('leave_types', 'fk_leave_types_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('holidays', 'fk_holidays_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('leave_requests', 'fk_leave_requests_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('leave_requests', 'fk_leave_requests_user',
    'FOREIGN KEY (user_id) REFERENCES users (id)');
CALL add_constraint_if_missing('leave_requests', 'fk_leave_requests_type',
    'FOREIGN KEY (leave_type_id) REFERENCES leave_types (id)');
CALL add_constraint_if_missing('leave_requests', 'ck_leave_requests_dates',
    'CHECK (end_date >= start_date)');
CALL add_constraint_if_missing('staff_attendance', 'fk_staff_attendance_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('staff_attendance', 'fk_staff_attendance_user',
    'FOREIGN KEY (user_id) REFERENCES users (id)');


-- 4. The module that makes a role "HR"

INSERT INTO modules (module_key, module_name, status)
SELECT 'HRMS', 'HRMS', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'HRMS');

DROP PROCEDURE check_school_ids_converted;
DROP PROCEDURE add_column_if_missing;
DROP PROCEDURE add_index_if_missing;
DROP PROCEDURE add_constraint_if_missing;


-- To let a school use the module, record the purchase (14 is the id of the school in the
-- schools table), then select it for the HR role with PUT /api/v1/school-roles/{roleId}/modules:
--
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'HRMS';
