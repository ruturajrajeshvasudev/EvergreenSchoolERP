-- Student attendance by the class teacher (MySQL 8)
--
-- Take a backup first, then run this once, after 012 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/013_student_attendance.sql
--
-- Only absent students are saved, so the tables stay small:
--   class_attendance   one row per class and section and day: the attendance was taken
--   student_absences   one row per absent student and day
--
-- Safe to run again, and safe to run after the application has started. No existing table
-- or value is changed, and nothing is dropped except this script's own procedures.

DROP PROCEDURE IF EXISTS add_constraint_if_missing;
DROP PROCEDURE IF EXISTS check_earlier_scripts;

DELIMITER $$

-- Stops the script if 011 has not been run yet
CREATE PROCEDURE check_earlier_scripts()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'school_classes'
          AND column_name = 'class_teacher_id'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Please run the scripts up to 011_class_teacher.sql first. Nothing was changed.';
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

-- student_ids: the students.id of everybody who was in the class that day, for example
-- [101, 102, 103]. A student in this list who is not in student_absences was present.
-- Somebody who joined the class later is not in the list, so that day never counts for
-- them. No row for a day: nobody has marked it.

CREATE TABLE IF NOT EXISTS class_attendance (
    class_id        BIGINT      NOT NULL,
    attendance_date DATE        NOT NULL,
    school_id       BIGINT      NOT NULL,
    student_ids     JSON        NOT NULL,
    created_by      BIGINT      NOT NULL,
    created_at      DATETIME(6) NOT NULL,
    modified_by     BIGINT      NULL,
    updated_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (class_id, attendance_date),
    KEY idx_class_attendance_school_date (school_id, attendance_date)
);

-- A student can be absent only once a day, also when they change class on that day

CREATE TABLE IF NOT EXISTS student_absences (
    class_id        BIGINT      NOT NULL,
    attendance_date DATE        NOT NULL,
    student_id      BIGINT      NOT NULL,
    school_id       BIGINT      NOT NULL,
    created_by      BIGINT      NOT NULL,
    created_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (class_id, attendance_date, student_id),
    UNIQUE KEY uk_student_absences_student_date (student_id, attendance_date),
    KEY idx_student_absences_school_date (school_id, attendance_date)
);


-- 2. Rules between the tables

CALL add_constraint_if_missing('class_attendance', 'fk_class_attendance_class',
    'FOREIGN KEY (class_id) REFERENCES school_classes (id)');
CALL add_constraint_if_missing('class_attendance', 'fk_class_attendance_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('student_absences', 'fk_student_absences_day',
    'FOREIGN KEY (class_id, attendance_date) REFERENCES class_attendance (class_id, attendance_date)');
CALL add_constraint_if_missing('student_absences', 'fk_student_absences_student',
    'FOREIGN KEY (student_id) REFERENCES students (id)');
CALL add_constraint_if_missing('student_absences', 'fk_student_absences_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');


-- 3. The module that a school purchases. Nothing happens if it is there already.

INSERT INTO modules (module_key, module_name, status)
SELECT 'ATTENDANCE', 'Attendance', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'ATTENDANCE');

DROP PROCEDURE check_earlier_scripts;
DROP PROCEDURE add_constraint_if_missing;

SELECT 'The attendance tables are ready' AS result;


-- To let a school use the module, record the purchase (14 is the id of the school in the
-- schools table). No role is needed: every class teacher of the school can then use it.
--
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'ATTENDANCE';
