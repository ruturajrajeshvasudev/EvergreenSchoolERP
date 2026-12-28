-- Student registration: students, their guardians, and their class in each academic year (MySQL 8)
--
-- Take a backup first, then run this once, after 005 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/008_student_registration.sql
--
-- The school_id columns hold schools.id, the primary key.
-- Safe to run again, and safe to run after the application has started.
-- Nothing is dropped except this script's own procedures. No existing table is changed.

DROP PROCEDURE IF EXISTS add_constraint_if_missing;
DROP PROCEDURE IF EXISTS check_earlier_scripts;

DELIMITER $$

-- Stops the script if 003 or 005 has not been run yet
CREATE PROCEDURE check_earlier_scripts()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'class_sections'
          AND column_name = 'school_id'
          AND data_type = 'bigint'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Please run 003_academic_management.sql and 005_school_primary_key.sql first. Nothing was changed.';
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

CALL check_earlier_scripts();


-- 1. Tables

-- status: ACTIVE, INACTIVE, TRANSFERRED or PASSED_OUT

CREATE TABLE IF NOT EXISTS students (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    school_id            BIGINT       NOT NULL,
    admission_number     VARCHAR(50)  NOT NULL,
    admission_date       DATE         NOT NULL,
    first_name           VARCHAR(100) NOT NULL,
    middle_name          VARCHAR(100) NULL,
    last_name            VARCHAR(100) NULL,
    gender               VARCHAR(20)  NOT NULL,
    date_of_birth        DATE         NOT NULL,
    blood_group          VARCHAR(20)  NULL,
    mobile               VARCHAR(20)  NULL,
    email                VARCHAR(150) NULL,
    address              VARCHAR(500) NULL,
    previous_school_name VARCHAR(200) NULL,
    status               VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_by           BIGINT       NOT NULL,
    created_at           DATETIME(6)  NOT NULL,
    modified_by          BIGINT       NULL,
    updated_at           DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_students_school_admission (school_id, admission_number),
    KEY idx_students_school (school_id)
);

-- A guardian who was removed stays as INACTIVE. Exactly one ACTIVE guardian of a
-- student is the primary contact.

CREATE TABLE IF NOT EXISTS student_guardians (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    student_id         BIGINT       NOT NULL,
    guardian_name      VARCHAR(150) NOT NULL,
    relationship       VARCHAR(20)  NOT NULL,
    mobile             VARCHAR(20)  NOT NULL,
    email              VARCHAR(150) NULL,
    occupation         VARCHAR(100) NULL,
    is_primary_contact BOOLEAN      NOT NULL,
    status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_by         BIGINT       NOT NULL,
    created_at         DATETIME(6)  NOT NULL,
    modified_by        BIGINT       NULL,
    updated_at         DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_student_guardians_student (student_id)
);

-- One row per student and academic_years row: a year in a school, a semester in a
-- college. A roll number is unique in its section and can be left empty.

CREATE TABLE IF NOT EXISTS student_academic_mapping (
    id               BIGINT      NOT NULL AUTO_INCREMENT,
    school_id        BIGINT      NOT NULL,
    student_id       BIGINT      NOT NULL,
    academic_year_id BIGINT      NOT NULL,
    class_id         BIGINT      NOT NULL,
    section_id       BIGINT      NOT NULL,
    roll_number      VARCHAR(20) NULL,
    status           VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by       BIGINT      NOT NULL,
    created_at       DATETIME(6) NOT NULL,
    modified_by      BIGINT      NULL,
    updated_at       DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_student_academic_mapping_year (student_id, academic_year_id),
    UNIQUE KEY uk_student_academic_mapping_roll (section_id, roll_number)
);


-- 2. Rules between the tables

CALL add_constraint_if_missing('students', 'fk_students_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('student_guardians', 'fk_student_guardians_student',
    'FOREIGN KEY (student_id) REFERENCES students (id)');
CALL add_constraint_if_missing('student_academic_mapping', 'fk_student_academic_mapping_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('student_academic_mapping', 'fk_student_academic_mapping_student',
    'FOREIGN KEY (student_id) REFERENCES students (id)');
CALL add_constraint_if_missing('student_academic_mapping', 'fk_student_academic_mapping_year',
    'FOREIGN KEY (academic_year_id) REFERENCES academic_years (id)');
CALL add_constraint_if_missing('student_academic_mapping', 'fk_student_academic_mapping_class',
    'FOREIGN KEY (class_id) REFERENCES school_classes (id)');
CALL add_constraint_if_missing('student_academic_mapping', 'fk_student_academic_mapping_section',
    'FOREIGN KEY (section_id) REFERENCES class_sections (id)');


-- 3. The module that controls who may manage students. Nothing happens if it is there already.

INSERT INTO modules (module_key, module_name, status)
SELECT 'STUDENT_MGMT', 'Student Management', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'STUDENT_MGMT');

DROP PROCEDURE check_earlier_scripts;
DROP PROCEDURE add_constraint_if_missing;


-- To let a school use the module, record the purchase (14 is the id of the school in the
-- schools table), then select it for a role with PUT /api/v1/school-roles/{roleId}/modules:
--
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'STUDENT_MGMT';
