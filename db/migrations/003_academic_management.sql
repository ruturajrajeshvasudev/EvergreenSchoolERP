-- Academic management: academic years, classes, sections and subjects (MySQL 8)
--
-- Take a backup first, then run this once, after 001 and 002:
--   mysql -u root -p evergreen_school < db/migrations/003_academic_management.sql
--
-- The school_id columns hold schools.id, the primary key.
-- Safe to run again, and safe to run after the application has started.
-- Nothing is dropped except this script's own procedure.


-- 1. Tables
--
-- A row in academic_years is one period of teaching: a full year in a school
-- ("2026-2027"), or one semester in a college ("2026-27 Odd Semester").
-- Both semesters have the same year_label ("2026-27"), so that yearly fees and
-- results can combine them.

CREATE TABLE IF NOT EXISTS academic_years (
    id                BIGINT      NOT NULL AUTO_INCREMENT,
    school_id         BIGINT      NOT NULL,
    year_name         VARCHAR(50) NOT NULL,
    year_label        VARCHAR(20) NOT NULL,
    start_date        DATE        NOT NULL,
    end_date          DATE        NOT NULL,
    status            VARCHAR(20) NOT NULL,
    -- Filled only for the CURRENT year. Being unique, it stops a second one.
    current_school_id BIGINT      GENERATED ALWAYS AS (IF(status = 'CURRENT', school_id, NULL)) STORED,
    created_by        BIGINT      NOT NULL,
    created_at        DATETIME(6) NOT NULL,
    modified_by       BIGINT      NULL,
    updated_at        DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_academic_years_school_name (school_id, year_name),
    UNIQUE KEY uk_academic_years_current (current_school_id)
);

-- "Class 5" in a school, "BSc CS Semester 1" in a college

CREATE TABLE IF NOT EXISTS school_classes (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    school_id        BIGINT       NOT NULL,
    academic_year_id BIGINT       NOT NULL,
    class_name       VARCHAR(100) NOT NULL,
    display_order    INT          NOT NULL,
    section_capacity INT          NOT NULL,
    status           VARCHAR(20)  NOT NULL,
    created_by       BIGINT       NOT NULL,
    created_at       DATETIME(6)  NOT NULL,
    modified_by      BIGINT       NULL,
    updated_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_school_classes_year_name (academic_year_id, class_name)
);

CREATE TABLE IF NOT EXISTS class_sections (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    school_id    BIGINT      NOT NULL,
    class_id     BIGINT      NOT NULL,
    section_name VARCHAR(20) NOT NULL,
    room         VARCHAR(50) NOT NULL,
    status       VARCHAR(20) NOT NULL,
    created_by   BIGINT      NOT NULL,
    created_at   DATETIME(6) NOT NULL,
    modified_by  BIGINT      NULL,
    updated_at   DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_class_sections_class_name (class_id, section_name)
);

CREATE TABLE IF NOT EXISTS subjects (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    school_id        BIGINT       NOT NULL,
    academic_year_id BIGINT       NOT NULL,
    subject_name     VARCHAR(100) NOT NULL,
    subject_code     VARCHAR(30)  NOT NULL,
    department       VARCHAR(100) NOT NULL,
    status           VARCHAR(20)  NOT NULL,
    created_by       BIGINT       NOT NULL,
    created_at       DATETIME(6)  NOT NULL,
    modified_by      BIGINT       NULL,
    updated_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_subjects_year_code (academic_year_id, subject_code)
);


-- 2. Rules between the tables

DROP PROCEDURE IF EXISTS add_constraint_if_missing;

DELIMITER $$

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

CALL add_constraint_if_missing('academic_years', 'ck_academic_years_dates',
    'CHECK (end_date > start_date)');
CALL add_constraint_if_missing('school_classes', 'fk_school_classes_year',
    'FOREIGN KEY (academic_year_id) REFERENCES academic_years (id)');
CALL add_constraint_if_missing('class_sections', 'fk_class_sections_class',
    'FOREIGN KEY (class_id) REFERENCES school_classes (id)');
CALL add_constraint_if_missing('subjects', 'fk_subjects_year',
    'FOREIGN KEY (academic_year_id) REFERENCES academic_years (id)');

DROP PROCEDURE add_constraint_if_missing;


-- 3. The module that controls who may manage classes, sections and subjects

INSERT INTO modules (module_key, module_name, status)
SELECT 'ACADEMIC_MGMT', 'Academic Management', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'ACADEMIC_MGMT');


-- 4. The change of academic year or semester is done by hand with two procedures.
--    005_school_primary_key.sql adds them, so run that one too.


-- To let an existing school use the module, record the purchase (14 is the id of the
-- school in the schools table), then select it for a role with PUT /api/v1/school-roles/{roleId}/modules:
--
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'ACADEMIC_MGMT';
