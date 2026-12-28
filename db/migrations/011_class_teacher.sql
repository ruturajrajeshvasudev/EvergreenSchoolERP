-- Every class and section can have a class teacher (MySQL 8)
--
-- Run this after 010 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/011_class_teacher.sql
--
-- It adds school_classes.class_teacher_id (a users.id). It is empty for the classes that
-- are there already. No other value changes. Safe to run again.
-- Do not run 010 again after this: it would bring back a year change without class teachers.

DROP PROCEDURE IF EXISTS add_class_teacher;

DELIMITER $$

CREATE PROCEDURE add_class_teacher()
BEGIN
    -- 010 adds the first and drops the second, near its end
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = 'subjects'
          AND constraint_name = 'fk_subjects_teacher'
    ) OR EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name = 'class_conversion'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Please run 010_classes_and_subjects.sql first. Nothing was changed.';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'school_classes'
          AND column_name = 'class_teacher_id'
    ) THEN
        ALTER TABLE school_classes
            ADD COLUMN class_teacher_id BIGINT NULL AFTER section_capacity;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = 'school_classes'
          AND constraint_name = 'fk_school_classes_class_teacher'
    ) THEN
        ALTER TABLE school_classes
            ADD CONSTRAINT fk_school_classes_class_teacher
                FOREIGN KEY (class_teacher_id) REFERENCES users (id);
    END IF;
END$$

DELIMITER ;

CALL add_class_teacher();
DROP PROCEDURE add_class_teacher;


-- The next academic year also copies the class teachers. Called as before.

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
