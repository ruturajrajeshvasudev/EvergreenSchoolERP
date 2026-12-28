-- Exams, marks and report cards (MySQL 8)
--
-- Take a backup first, then run this once, after 015 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/016_examination.sql
--
--   exams           one row per exam, for example the mid-term exam
--   exam_classes    one row per exam and class, with its lock
--   exam_subjects   what each subject of a class is out of
--   exam_marks      one row per student and subject of an exam
--   grade_ranges    the grades of a school, per academic year
--
-- Totals, percentages and grades are not stored: they are worked out from the marks. The
-- next academic year copies the grades, not the exams.
--
-- Safe to run again, and safe to run after the application has started. No existing value
-- is changed. Do not run 010, 011 or 015 again after this: they would bring back a year
-- change without the grades.

DROP PROCEDURE IF EXISTS add_constraint_if_missing;
DROP PROCEDURE IF EXISTS check_earlier_scripts;

DELIMITER $$

-- Stops the script if 015 has not been run yet. Hibernate adds the column of 015 by itself
-- when the application was started first, but not the foreign key.
CREATE PROCEDURE check_earlier_scripts()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = 'timetable_slots'
          AND constraint_name = 'fk_timetable_slots_period'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Please run the scripts up to 015_timetable.sql first. Nothing was changed.';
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

-- status is DRAFT (only the Super Admin sees it) or OPEN

CREATE TABLE IF NOT EXISTS exams (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    school_id        BIGINT       NOT NULL,
    academic_year_id BIGINT       NOT NULL,
    exam_name        VARCHAR(100) NOT NULL,
    description      VARCHAR(500) NULL,
    start_date       DATE         NOT NULL,
    end_date         DATE         NOT NULL,
    status           VARCHAR(20)  NOT NULL,
    created_by       BIGINT       NOT NULL,
    created_at       DATETIME(6)  NOT NULL,
    modified_by      BIGINT       NULL,
    updated_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exams_year_name (academic_year_id, exam_name)
);

-- status is OPEN (marks can be entered) or LOCKED (the report cards are ready).
-- student_ids: the students.id of everybody who was in the class when it was locked, for
-- example [101, 102, 103]. So the result stays when a student changes class or leaves.

CREATE TABLE IF NOT EXISTS exam_classes (
    exam_id     BIGINT      NOT NULL,
    class_id    BIGINT      NOT NULL,
    school_id   BIGINT      NOT NULL,
    status      VARCHAR(20) NOT NULL,
    student_ids JSON        NULL,
    locked_by   BIGINT      NULL,
    locked_at   DATETIME(6) NULL,
    reopened_by BIGINT      NULL,
    reopened_at DATETIME(6) NULL,
    created_by  BIGINT      NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (exam_id, class_id),
    KEY idx_exam_classes_class (class_id)
);

-- What each subject of the class is out of. A subject without theory or without practical
-- has NULL there.

CREATE TABLE IF NOT EXISTS exam_subjects (
    id                      BIGINT        NOT NULL AUTO_INCREMENT,
    school_id               BIGINT        NOT NULL,
    exam_id                 BIGINT        NOT NULL,
    class_id                BIGINT        NOT NULL,
    subject_id              BIGINT        NOT NULL,
    theory_max_marks        DECIMAL(6, 2) NULL,
    theory_passing_marks    DECIMAL(6, 2) NULL,
    practical_max_marks     DECIMAL(6, 2) NULL,
    practical_passing_marks DECIMAL(6, 2) NULL,
    created_by              BIGINT        NOT NULL,
    created_at              DATETIME(6)   NOT NULL,
    modified_by             BIGINT        NULL,
    updated_at              DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_subjects_exam_subject (exam_id, subject_id),
    KEY idx_exam_subjects_exam_class (exam_id, class_id)
);

-- No row: nothing was entered for this student yet. not_applicable: the student does not
-- take this subject, so it does not count.

CREATE TABLE IF NOT EXISTS exam_marks (
    exam_subject_id  BIGINT        NOT NULL,
    student_id       BIGINT        NOT NULL,
    school_id        BIGINT        NOT NULL,
    theory_marks     DECIMAL(6, 2) NULL,
    theory_absent    BOOLEAN       NOT NULL,
    practical_marks  DECIMAL(6, 2) NULL,
    practical_absent BOOLEAN       NOT NULL,
    not_applicable   BOOLEAN       NOT NULL,
    created_by       BIGINT        NOT NULL,
    created_at       DATETIME(6)   NOT NULL,
    modified_by      BIGINT        NULL,
    updated_at       DATETIME(6)   NOT NULL,
    PRIMARY KEY (exam_subject_id, student_id),
    KEY idx_exam_marks_student (student_id)
);

-- A grade goes from its lowest percentage up to the next grade

CREATE TABLE IF NOT EXISTS grade_ranges (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    school_id        BIGINT        NOT NULL,
    academic_year_id BIGINT        NOT NULL,
    grade_name       VARCHAR(10)   NOT NULL,
    min_percentage   DECIMAL(5, 2) NOT NULL,
    created_by       BIGINT        NOT NULL,
    created_at       DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_grade_ranges_year_name (academic_year_id, grade_name),
    UNIQUE KEY uk_grade_ranges_year_percentage (academic_year_id, min_percentage)
);


-- 2. Rules between the tables

CALL add_constraint_if_missing('exams', 'fk_exams_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('exams', 'fk_exams_year',
    'FOREIGN KEY (academic_year_id) REFERENCES academic_years (id)');
CALL add_constraint_if_missing('exams', 'ck_exams_dates',
    'CHECK (end_date >= start_date)');
CALL add_constraint_if_missing('exam_classes', 'fk_exam_classes_exam',
    'FOREIGN KEY (exam_id) REFERENCES exams (id)');
CALL add_constraint_if_missing('exam_classes', 'fk_exam_classes_class',
    'FOREIGN KEY (class_id) REFERENCES school_classes (id)');
CALL add_constraint_if_missing('exam_classes', 'fk_exam_classes_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('exam_subjects', 'fk_exam_subjects_class',
    'FOREIGN KEY (exam_id, class_id) REFERENCES exam_classes (exam_id, class_id)');
CALL add_constraint_if_missing('exam_subjects', 'fk_exam_subjects_subject',
    'FOREIGN KEY (subject_id) REFERENCES subjects (id)');
CALL add_constraint_if_missing('exam_subjects', 'fk_exam_subjects_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('exam_marks', 'fk_exam_marks_subject',
    'FOREIGN KEY (exam_subject_id) REFERENCES exam_subjects (id)');
CALL add_constraint_if_missing('exam_marks', 'fk_exam_marks_student',
    'FOREIGN KEY (student_id) REFERENCES students (id)');
CALL add_constraint_if_missing('exam_marks', 'fk_exam_marks_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('grade_ranges', 'fk_grade_ranges_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('grade_ranges', 'fk_grade_ranges_year',
    'FOREIGN KEY (academic_year_id) REFERENCES academic_years (id)');


-- 3. The next academic year also copies the grades. Called as before.

DROP PROCEDURE IF EXISTS prepare_academic_year;

DELIMITER $$

CREATE PROCEDURE prepare_academic_year(
    IN p_school_id BIGINT, IN p_year_name VARCHAR(50), IN p_year_label VARCHAR(20),
    IN p_start_date DATE, IN p_end_date DATE, IN p_copy_from VARCHAR(50))
BEGIN
    DECLARE v_school_id BIGINT;
    DECLARE v_admin_id BIGINT;
    DECLARE v_old_year BIGINT;
    DECLARE v_new_year BIGINT;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    -- The lock makes a second call for the same school wait
    SET v_school_id = (SELECT id FROM schools
                       WHERE id = p_school_id AND deleted_at IS NULL FOR UPDATE);
    SET v_admin_id = (SELECT id FROM users WHERE username = 'root' AND school_id IS NULL);
    SET v_old_year = (SELECT id FROM academic_years
                      WHERE school_id = p_school_id
                        AND ((p_copy_from IS NULL AND status = 'CURRENT')
                             OR year_name = p_copy_from));

    IF v_school_id IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The school was not found.';
    END IF;

    IF p_copy_from IS NOT NULL AND v_old_year IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The academic year to copy from was not found.';
    END IF;

    IF EXISTS (SELECT 1 FROM academic_years
               WHERE school_id = p_school_id AND year_name = p_year_name) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The school already has this academic year.';
    END IF;

    IF EXISTS (SELECT 1 FROM academic_years
               WHERE school_id = p_school_id
                 AND start_date <= p_end_date AND end_date >= p_start_date) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The dates overlap another academic year of this school.';
    END IF;

    INSERT INTO academic_years
        (school_id, year_name, year_label, start_date, end_date, status, created_by, created_at, updated_at)
    VALUES
        (v_school_id, p_year_name, p_year_label, p_start_date, p_end_date, 'UPCOMING',
         v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6));

    SET v_new_year = LAST_INSERT_ID();

    -- The school timings, without the timetables of the classes
    UPDATE academic_years new_year
    INNER JOIN academic_years old_year
        ON old_year.id = v_old_year
    SET new_year.school_start_time = old_year.school_start_time,
        new_year.school_end_time = old_year.school_end_time
    WHERE new_year.id = v_new_year;

    INSERT INTO timetable_periods
        (school_id, academic_year_id, period_type, period_name, start_time, end_time,
         created_by, created_at, updated_at)
    SELECT p.school_id, v_new_year, p.period_type, p.period_name, p.start_time, p.end_time,
           v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM timetable_periods p
    WHERE p.academic_year_id = v_old_year
    ORDER BY p.start_time;

    -- The grades of the report cards
    INSERT INTO grade_ranges
        (school_id, academic_year_id, grade_name, min_percentage, created_by, created_at)
    SELECT g.school_id, v_new_year, g.grade_name, g.min_percentage,
           v_admin_id, CURRENT_TIMESTAMP(6)
    FROM grade_ranges g
    WHERE g.academic_year_id = v_old_year
    ORDER BY g.min_percentage DESC;

    -- A class teacher who was blocked or deleted is not copied
    INSERT INTO school_classes
        (school_id, academic_year_id, class_name, section_name, room, display_order,
         section_capacity, class_teacher_id, status, created_by, created_at, updated_at)
    SELECT c.school_id, v_new_year, c.class_name, c.section_name, c.room, c.display_order,
           c.section_capacity, u.id, 'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM school_classes c
    LEFT JOIN users u
        ON u.id = c.class_teacher_id AND u.school_id = c.school_id AND u.status = 'ACTIVE'
    WHERE c.academic_year_id = v_old_year AND c.status = 'ACTIVE';

    -- A teacher who was blocked or deleted is not copied: the subject then has none
    INSERT INTO subjects
        (school_id, class_id, subject_name, subject_code, department, teacher_id,
         status, created_by, created_at, updated_at)
    SELECT b.school_id, new_class.id, b.subject_name, b.subject_code, b.department, u.id,
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM subjects b
    INNER JOIN school_classes old_class
        ON old_class.id = b.class_id AND old_class.academic_year_id = v_old_year
    INNER JOIN school_classes new_class
        ON new_class.academic_year_id = v_new_year AND new_class.class_name = old_class.class_name
        AND new_class.section_key = old_class.section_key
    LEFT JOIN users u
        ON u.id = b.teacher_id AND u.school_id = b.school_id AND u.status = 'ACTIVE'
    WHERE b.status = 'ACTIVE';

    -- Fee structures of the copied classes. Nobody is charged by this.
    INSERT INTO fee_structures
        (school_id, class_id, structure_name, status, created_by, created_at, updated_at)
    SELECT f.school_id, new_class.id, f.structure_name,
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM fee_structures f
    INNER JOIN school_classes old_class
        ON old_class.id = f.class_id AND old_class.academic_year_id = v_old_year
    INNER JOIN school_classes new_class
        ON new_class.academic_year_id = v_new_year AND new_class.class_name = old_class.class_name
        AND new_class.section_key = old_class.section_key
    WHERE f.status = 'ACTIVE';

    -- Due dates move by as many months as there are between the two start dates
    INSERT INTO fee_structure_items
        (fee_structure_id, fee_type_id, amount, due_date, status, created_by, created_at, updated_at)
    SELECT new_structure.id, i.fee_type_id, i.amount,
           DATE_ADD(i.due_date, INTERVAL ROUND(DATEDIFF(p_start_date, old_year.start_date) / 30.44) MONTH),
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM fee_structure_items i
    INNER JOIN fee_types t
        ON t.id = i.fee_type_id AND t.status = 'ACTIVE'
    INNER JOIN fee_structures f
        ON f.id = i.fee_structure_id AND f.status = 'ACTIVE'
    INNER JOIN school_classes old_class
        ON old_class.id = f.class_id AND old_class.academic_year_id = v_old_year
    INNER JOIN academic_years old_year
        ON old_year.id = old_class.academic_year_id
    INNER JOIN school_classes new_class
        ON new_class.academic_year_id = v_new_year AND new_class.class_name = old_class.class_name
        AND new_class.section_key = old_class.section_key
    INNER JOIN fee_structures new_structure
        ON new_structure.class_id = new_class.id AND new_structure.structure_name = f.structure_name
    WHERE i.status = 'ACTIVE';

    COMMIT;

    SELECT y.year_name, y.year_label, y.status,
           (SELECT COUNT(DISTINCT class_name) FROM school_classes WHERE academic_year_id = y.id) AS classes,
           (SELECT COUNT(*) FROM school_classes WHERE academic_year_id = y.id) AS sections,
           (SELECT COUNT(*) FROM subjects b INNER JOIN school_classes c ON c.id = b.class_id
            WHERE c.academic_year_id = y.id) AS subjects,
           (SELECT COUNT(*) FROM fee_structures f INNER JOIN school_classes c ON c.id = f.class_id
            WHERE c.academic_year_id = y.id) AS fee_structures
    FROM academic_years y
    WHERE y.id = v_new_year;
END$$

DELIMITER ;


-- 4. The module that a school purchases. Nothing happens if it is there already.

INSERT INTO modules (module_key, module_name, status)
SELECT 'EXAMINATION', 'Examination', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'EXAMINATION');

DROP PROCEDURE check_earlier_scripts;
DROP PROCEDURE add_constraint_if_missing;

SELECT 'The examination tables are ready' AS result;


-- To let a school use the module, record the purchase (14 is the id of the school in the
-- schools table). No role is needed: the Super Admin and the teachers can use it.
--
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'EXAMINATION';
