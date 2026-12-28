-- Whole-class promotion (MySQL 8)
--
-- Take a backup first, then run this once, after 016 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/017_class_promotion.sql
--
-- No new table. The request of the class teacher is kept in the class of the old year:
--   school_classes             promotion_status and who sent, approved or returned it
--   student_academic_mapping   what is decided for each student, and the new class
--
-- The students only move when the Super Admin approves: each one then gets a new row in
-- student_academic_mapping for the new year. The old row stays.
--
-- Safe to run again, and safe to run after the application has started. No existing value
-- is changed.

DROP PROCEDURE IF EXISTS check_earlier_scripts;
DROP PROCEDURE IF EXISTS add_column_if_missing;
DROP PROCEDURE IF EXISTS add_constraint_if_missing;

DELIMITER $$

-- Stops the script if 016 has not been run yet
CREATE PROCEDURE check_earlier_scripts()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = 'exam_classes'
          AND constraint_name = 'fk_exam_classes_class'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Please run the scripts up to 016_examination.sql first. Nothing was changed.';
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


-- 1. The class. promotion_status is NULL (nothing sent), REQUESTED, RETURNED or APPROVED.

CALL add_column_if_missing('school_classes', 'promotion_status', 'VARCHAR(20) NULL');
CALL add_column_if_missing('school_classes', 'promotion_requested_by', 'BIGINT NULL');
CALL add_column_if_missing('school_classes', 'promotion_requested_at', 'DATETIME(6) NULL');
CALL add_column_if_missing('school_classes', 'promotion_decided_by', 'BIGINT NULL');
CALL add_column_if_missing('school_classes', 'promotion_decided_at', 'DATETIME(6) NULL');
CALL add_column_if_missing('school_classes', 'promotion_note', 'VARCHAR(300) NULL');


-- 2. The student in this class. promotion_decision is PROMOTE, REPEAT, LEFT, PASSED_OUT, or
-- NULL when the management still has to decide. next_class_id is only for the first two.

CALL add_column_if_missing('student_academic_mapping', 'promotion_decision', 'VARCHAR(20) NULL');
CALL add_column_if_missing('student_academic_mapping', 'next_class_id', 'BIGINT NULL');

CALL add_constraint_if_missing('student_academic_mapping', 'fk_student_academic_mapping_next_class',
    'FOREIGN KEY (next_class_id) REFERENCES school_classes (id)');

DROP PROCEDURE check_earlier_scripts;
DROP PROCEDURE add_column_if_missing;
DROP PROCEDURE add_constraint_if_missing;

SELECT 'The promotion columns are ready' AS result;
