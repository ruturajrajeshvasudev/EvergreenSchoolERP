-- Timetables: the school day, and the week of every class (MySQL 8)
--
-- Take a backup first, then run this once, after 014 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/015_timetable.sql
--
--   academic_years      gets when the school day starts and ends
--   timetable_periods   one row per period and break, the same for all classes and days
--   timetable_slots     one row per lesson: class, subject, day, period
--
-- The room is school_classes.room, which is there already. The teacher is
-- subjects.teacher_id. The next academic year copies the periods, not the lessons.
--
-- Safe to run again, and safe to run after the application has started. No existing value
-- is changed. Do not run 010 or 011 again after this: they would bring back a year change
-- without the periods.

DROP PROCEDURE IF EXISTS add_constraint_if_missing;
DROP PROCEDURE IF EXISTS add_school_times;

DELIMITER $$

-- Stops the script if 011 has not been run yet
CREATE PROCEDURE add_school_times()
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

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'academic_years'
          AND column_name = 'school_start_time'
    ) THEN
        ALTER TABLE academic_years
            ADD COLUMN school_start_time TIME NULL AFTER end_date,
            ADD COLUMN school_end_time TIME NULL AFTER school_start_time;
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

CALL add_school_times();


-- 1. Tables

-- period_type is PERIOD or BREAK

CREATE TABLE IF NOT EXISTS timetable_periods (
    id               BIGINT      NOT NULL AUTO_INCREMENT,
    school_id        BIGINT      NOT NULL,
    academic_year_id BIGINT      NOT NULL,
    period_type      VARCHAR(20) NOT NULL,
    period_name      VARCHAR(50) NOT NULL,
    start_time       TIME        NOT NULL,
    end_time         TIME        NOT NULL,
    created_by       BIGINT      NOT NULL,
    created_at       DATETIME(6) NOT NULL,
    modified_by      BIGINT      NULL,
    updated_at       DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_timetable_periods_year (academic_year_id)
);

-- day_of_week is MONDAY to SUNDAY. room is only filled for a lesson in another room than
-- that of the class, such as a lab. A class has one lesson at a time.

CREATE TABLE IF NOT EXISTS timetable_slots (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    school_id   BIGINT      NOT NULL,
    class_id    BIGINT      NOT NULL,
    subject_id  BIGINT      NOT NULL,
    day_of_week VARCHAR(10) NOT NULL,
    period_id   BIGINT      NOT NULL,
    room        VARCHAR(50) NULL,
    created_by  BIGINT      NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    modified_by BIGINT      NULL,
    updated_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_timetable_slots_class_day_period (class_id, day_of_week, period_id),
    KEY idx_timetable_slots_period_day (period_id, day_of_week),
    KEY idx_timetable_slots_subject (subject_id)
);


-- 2. Rules between the tables

CALL add_constraint_if_missing('timetable_periods', 'fk_timetable_periods_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('timetable_periods', 'fk_timetable_periods_year',
    'FOREIGN KEY (academic_year_id) REFERENCES academic_years (id)');
CALL add_constraint_if_missing('timetable_periods', 'ck_timetable_periods_times',
    'CHECK (end_time > start_time)');
CALL add_constraint_if_missing('timetable_slots', 'fk_timetable_slots_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('timetable_slots', 'fk_timetable_slots_class',
    'FOREIGN KEY (class_id) REFERENCES school_classes (id)');
CALL add_constraint_if_missing('timetable_slots', 'fk_timetable_slots_subject',
    'FOREIGN KEY (subject_id) REFERENCES subjects (id)');
CALL add_constraint_if_missing('timetable_slots', 'fk_timetable_slots_period',
    'FOREIGN KEY (period_id) REFERENCES timetable_periods (id)');


-- 3. The next academic year also copies the school timings. Called as before.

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
SELECT 'TIMETABLE_MGMT', 'Timetable Management', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'TIMETABLE_MGMT');

DROP PROCEDURE add_school_times;
DROP PROCEDURE add_constraint_if_missing;

SELECT 'The timetable tables are ready' AS result;


-- To let a school use the module, record the purchase (14 is the id of the school in the
-- schools table). No role is needed: the Super Admin and the class teachers can use it.
--
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'TIMETABLE_MGMT';
