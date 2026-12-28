-- Classes and sections become one table, and a subject has its class and teacher (MySQL 8)
--
-- Stop the backend and take a backup first. Then run this, after 009 and before starting
-- the new version:
--   mysql -u root -p evergreen_school < db/migrations/010_classes_and_subjects.sql
--
-- After it:
--   school_classes            one row per class and section: "Class 5" "A", "Class 5" "B".
--                             section_name is NULL when a class has only one section.
--   subjects                  belong to one of these rows, and have a teacher_id
--   student_academic_mapping  only class_id, no section_id
--   class_sections            is gone
--
-- What happens to the rows that are there already:
--   classes         every section becomes a row and keeps its name, room and status
--   students        stay in their class and section, with their roll number
--   subjects        belonged to a whole year, so every class of that year gets a copy,
--                   without a teacher. Make those that a class does not have inactive.
--   fee structures  every section gets its own copy, and the fees of the students point
--                   to the copy of their section. No amount or payment changes.
--
-- If a row cannot be converted for certain, it lists those rows and stops before
-- changing any row. Safe to run again, also after a stop halfway.
-- Do not run 003, 005 or 009 again after this.

-- MySQL Workbench refuses updates of whole tables otherwise. Only for this connection.
SET SQL_SAFE_UPDATES = 0;

DROP PROCEDURE IF EXISTS run_sql;
DROP PROCEDURE IF EXISTS check_before_conversion;
DROP PROCEDURE IF EXISTS add_column_if_missing;
DROP PROCEDURE IF EXISTS add_constraint_if_missing;
DROP PROCEDURE IF EXISTS drop_foreign_key_if_exists;
DROP PROCEDURE IF EXISTS drop_key_if_exists;
DROP PROCEDURE IF EXISTS drop_column_if_exists;
DROP PROCEDURE IF EXISTS convert_classes;

DELIMITER $$

CREATE PROCEDURE run_sql(IN p_sql TEXT)
BEGIN
    SET @ddl = p_sql;
    PREPARE statement FROM @ddl;
    EXECUTE statement;
    DEALLOCATE PREPARE statement;
END$$

CREATE PROCEDURE add_column_if_missing(
    IN p_table VARCHAR(64), IN p_column VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = p_table AND column_name = p_column
    ) THEN
        CALL run_sql(CONCAT('ALTER TABLE ', p_table, ' ADD COLUMN ', p_column, ' ', p_definition));
    END IF;
END$$

CREATE PROCEDURE add_constraint_if_missing(
    IN p_table VARCHAR(64), IN p_name VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE() AND table_name = p_table AND constraint_name = p_name
    ) THEN
        CALL run_sql(CONCAT('ALTER TABLE ', p_table, ' ADD CONSTRAINT ', p_name, ' ', p_definition));
    END IF;
END$$

CREATE PROCEDURE drop_foreign_key_if_exists(IN p_table VARCHAR(64), IN p_name VARCHAR(64))
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE() AND table_name = p_table AND constraint_name = p_name
          AND constraint_type = 'FOREIGN KEY'
    ) THEN
        CALL run_sql(CONCAT('ALTER TABLE ', p_table, ' DROP FOREIGN KEY ', p_name));
    END IF;
END$$

CREATE PROCEDURE drop_key_if_exists(IN p_table VARCHAR(64), IN p_name VARCHAR(64))
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = p_table AND index_name = p_name
    ) THEN
        CALL run_sql(CONCAT('ALTER TABLE ', p_table, ' DROP INDEX ', p_name));
    END IF;
END$$

CREATE PROCEDURE drop_column_if_exists(IN p_table VARCHAR(64), IN p_column VARCHAR(64))
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = p_table AND column_name = p_column
    ) THEN
        CALL run_sql(CONCAT('ALTER TABLE ', p_table, ' DROP COLUMN ', p_column));
    END IF;
END$$


-- 1. Stop if 009 has not been run yet, or if a row is not certain

CREATE PROCEDURE check_before_conversion()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = 'fee_receipt_counters'
          AND constraint_name = 'fk_fee_receipt_counters_school'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Please run 009_fee_management.sql first. Nothing was changed.';
    END IF;

    -- True until the conversion of this script is complete. Only 003 adds this rule.
    SET @to_convert = EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = 'class_sections'
          AND constraint_name = 'fk_class_sections_class');

    -- Remembers which section became which row. Its rows mean: the rows are converted,
    -- only the old columns are still there. It is dropped at the end.
    CREATE TABLE IF NOT EXISTS class_conversion (
        new_class_id   BIGINT NOT NULL,
        old_class_id   BIGINT NOT NULL,
        old_section_id BIGINT NULL,
        PRIMARY KEY (new_class_id),
        UNIQUE KEY uk_class_conversion_section (old_section_id)
    );

    IF @to_convert AND NOT EXISTS (SELECT 1 FROM class_conversion) THEN

        DROP TEMPORARY TABLE IF EXISTS uncertain_rows;
        CREATE TEMPORARY TABLE uncertain_rows AS
        SELECT 'class_sections' AS table_name, s.id AS row_id,
               'The section and its class belong to different schools' AS problem
        FROM class_sections s
        INNER JOIN school_classes c ON c.id = s.class_id
        WHERE c.school_id <> s.school_id
        UNION ALL
        SELECT 'student_academic_mapping', m.id,
               'The section is not in the class, or the class is not in the academic year'
        FROM student_academic_mapping m
        INNER JOIN class_sections s ON s.id = m.section_id
        INNER JOIN school_classes c ON c.id = m.class_id
        WHERE s.class_id <> m.class_id OR c.academic_year_id <> m.academic_year_id
        UNION ALL
        SELECT 'subjects', b.id,
               'Its academic year has no class. Add a class first, or delete the subject'
        FROM subjects b
        WHERE NOT EXISTS (
            SELECT 1 FROM school_classes c WHERE c.academic_year_id = b.academic_year_id);

        IF EXISTS (SELECT 1 FROM uncertain_rows) THEN
            SELECT table_name, row_id, problem FROM uncertain_rows ORDER BY table_name, row_id;
            DROP TEMPORARY TABLE uncertain_rows;
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'Correct the listed rows and run this again. Nothing was changed.';
        END IF;

        DROP TEMPORARY TABLE uncertain_rows;
    END IF;
END$$


-- 2. Convert the rows, all or nothing

CREATE PROCEDURE convert_classes()
BEGIN
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF @to_convert AND NOT EXISTS (SELECT 1 FROM class_conversion) THEN

        START TRANSACTION;

        -- The first section uses the row of its class, an active one if there is one.
        -- Every other section gets a new row.
        DROP TEMPORARY TABLE IF EXISTS numbered_sections;
        CREATE TEMPORARY TABLE numbered_sections AS
        SELECT s.id, s.class_id, s.section_name, s.room, s.status,
               ROW_NUMBER() OVER (PARTITION BY s.class_id
                                  ORDER BY s.status = 'ACTIVE' DESC, s.section_name, s.id) AS position
        FROM class_sections s;

        INSERT INTO school_classes
            (school_id, academic_year_id, class_name, section_name, room, display_order,
             section_capacity, status, created_by, created_at, modified_by, updated_at)
        SELECT c.school_id, c.academic_year_id, c.class_name, s.section_name, s.room, c.display_order,
               c.section_capacity, IF(c.status = 'ACTIVE', s.status, 'INACTIVE'),
               s.created_by, s.created_at, s.modified_by, s.updated_at
        FROM (SELECT n.section_name, n.room, n.status, n.class_id, n.position,
                     o.created_by, o.created_at, o.modified_by, o.updated_at
              FROM numbered_sections n
              INNER JOIN class_sections o ON o.id = n.id) s
        INNER JOIN school_classes c ON c.id = s.class_id
        WHERE s.position > 1
        ORDER BY c.id, s.position;

        UPDATE school_classes c
        INNER JOIN numbered_sections s
            ON s.class_id = c.id AND s.position = 1
        SET c.section_name = s.section_name,
            c.room = s.room,
            c.status = IF(c.status = 'ACTIVE', s.status, 'INACTIVE');

        INSERT INTO class_conversion (new_class_id, old_class_id, old_section_id)
        SELECT new_class.id, s.class_id, s.id
        FROM numbered_sections s
        INNER JOIN school_classes old_class
            ON old_class.id = s.class_id
        INNER JOIN school_classes new_class
            ON new_class.academic_year_id = old_class.academic_year_id
            AND new_class.class_name = old_class.class_name
            AND new_class.section_name = s.section_name;

        -- Classes without any section
        INSERT INTO class_conversion (new_class_id, old_class_id, old_section_id)
        SELECT c.id, c.id, NULL
        FROM school_classes c
        LEFT JOIN class_conversion done ON done.new_class_id = c.id
        WHERE done.new_class_id IS NULL;

        UPDATE student_academic_mapping m
        INNER JOIN class_conversion conversion
            ON conversion.old_section_id = m.section_id
        SET m.class_id = conversion.new_class_id;

        INSERT INTO subjects
            (school_id, academic_year_id, class_id, subject_name, subject_code, department,
             status, created_by, created_at, modified_by, updated_at)
        SELECT b.school_id, b.academic_year_id, c.id, b.subject_name, b.subject_code, b.department,
               IF(c.status = 'ACTIVE', b.status, 'INACTIVE'),
               b.created_by, b.created_at, b.modified_by, b.updated_at
        FROM subjects b
        INNER JOIN school_classes c ON c.academic_year_id = b.academic_year_id
        ORDER BY c.id, b.id;

        -- The rows without a class were copied above, and no other table uses their IDs
        DELETE FROM subjects WHERE COALESCE(class_id, 0) = 0;

        INSERT INTO fee_structures
            (school_id, class_id, structure_name, status, created_by, created_at, modified_by, updated_at)
        SELECT f.school_id, conversion.new_class_id, f.structure_name, f.status,
               f.created_by, f.created_at, f.modified_by, f.updated_at
        FROM fee_structures f
        INNER JOIN class_conversion conversion
            ON conversion.old_class_id = f.class_id AND conversion.new_class_id <> f.class_id
        ORDER BY f.id, conversion.new_class_id;

        INSERT INTO fee_structure_items
            (fee_structure_id, fee_type_id, amount, due_date, status,
             created_by, created_at, modified_by, updated_at)
        SELECT copy.id, i.fee_type_id, i.amount, i.due_date, i.status,
               i.created_by, i.created_at, i.modified_by, i.updated_at
        FROM fee_structure_items i
        INNER JOIN fee_structures f
            ON f.id = i.fee_structure_id
        INNER JOIN class_conversion conversion
            ON conversion.old_class_id = f.class_id AND conversion.new_class_id <> f.class_id
        INNER JOIN fee_structures copy
            ON copy.class_id = conversion.new_class_id AND copy.structure_name = f.structure_name
        ORDER BY copy.id, i.id;

        -- A student who moved to another class after the charge keeps the old structure
        UPDATE student_fees sf
        INNER JOIN fee_structures f
            ON f.id = sf.fee_structure_id
        INNER JOIN student_academic_mapping m
            ON m.student_id = sf.student_id AND m.academic_year_id = sf.academic_year_id
        INNER JOIN class_conversion conversion
            ON conversion.new_class_id = m.class_id AND conversion.old_class_id = f.class_id
        INNER JOIN fee_structures copy
            ON copy.class_id = m.class_id AND copy.structure_name = f.structure_name
        SET sf.fee_structure_id = copy.id;

        IF (SELECT COUNT(*) FROM class_sections)
                <> (SELECT COUNT(*) FROM class_conversion WHERE old_section_id IS NOT NULL) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'Not every section could be converted. No row was changed.';
        END IF;

        DROP TEMPORARY TABLE numbered_sections;

        COMMIT;
    END IF;
END$$

DELIMITER ;

CALL check_before_conversion();

CALL add_column_if_missing('school_classes', 'section_name', 'VARCHAR(20) NULL AFTER class_name');
-- Filled by MySQL. A unique key ignores NULL, so it uses an empty text for "no section".
CALL add_column_if_missing('school_classes', 'section_key',
    'VARCHAR(20) GENERATED ALWAYS AS (IFNULL(section_name, '''')) STORED AFTER section_name');
CALL add_column_if_missing('school_classes', 'room', 'VARCHAR(50) NULL AFTER section_key');
CALL add_constraint_if_missing('school_classes', 'uk_school_classes_year_section',
    'UNIQUE (academic_year_id, class_name, section_key)');
CALL drop_key_if_exists('school_classes', 'uk_school_classes_year_name');

CALL add_column_if_missing('subjects', 'class_id', 'BIGINT NULL AFTER school_id');
CALL add_column_if_missing('subjects', 'teacher_id', 'BIGINT NULL AFTER department');
CALL drop_foreign_key_if_exists('subjects', 'fk_subjects_year');
CALL drop_key_if_exists('subjects', 'uk_subjects_year_code');

CALL convert_classes();


-- 3. The new rules, and the old columns and table go

ALTER TABLE subjects
    MODIFY class_id BIGINT NOT NULL,
    MODIFY department VARCHAR(100) NULL;
CALL add_constraint_if_missing('subjects', 'uk_subjects_class_code', 'UNIQUE (class_id, subject_code)');
CALL add_constraint_if_missing('subjects', 'fk_subjects_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('subjects', 'fk_subjects_class',
    'FOREIGN KEY (class_id) REFERENCES school_classes (id)');
CALL add_constraint_if_missing('subjects', 'fk_subjects_teacher',
    'FOREIGN KEY (teacher_id) REFERENCES users (id)');
CALL drop_column_if_exists('subjects', 'academic_year_id');

CALL drop_foreign_key_if_exists('student_academic_mapping', 'fk_student_academic_mapping_section');
CALL drop_key_if_exists('student_academic_mapping', 'uk_student_academic_mapping_roll');
CALL drop_column_if_exists('student_academic_mapping', 'section_id');
CALL add_constraint_if_missing('student_academic_mapping', 'uk_student_academic_mapping_roll',
    'UNIQUE (class_id, roll_number)');

DROP TABLE IF EXISTS class_sections;
DROP TABLE IF EXISTS class_conversion;

DROP PROCEDURE check_before_conversion;
DROP PROCEDURE convert_classes;
DROP PROCEDURE add_column_if_missing;
DROP PROCEDURE add_constraint_if_missing;
DROP PROCEDURE drop_foreign_key_if_exists;
DROP PROCEDURE drop_key_if_exists;
DROP PROCEDURE drop_column_if_exists;
DROP PROCEDURE run_sql;


-- 4. The next academic year copies the new structure. Called as before.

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

    INSERT INTO school_classes
        (school_id, academic_year_id, class_name, section_name, room, display_order,
         section_capacity, status, created_by, created_at, updated_at)
    SELECT school_id, v_new_year, class_name, section_name, room, display_order,
           section_capacity, 'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM school_classes
    WHERE academic_year_id = v_old_year AND status = 'ACTIVE';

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
