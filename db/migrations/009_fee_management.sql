-- Fees: fee types, the fee structures of the classes, what each student owes, and the
-- payments (MySQL 8)
--
-- Take a backup first, then run this once, after 008 and before starting the new version:
--   mysql -u root -p evergreen_school < db/migrations/009_fee_management.sql
--
-- The school_id columns hold schools.id, the primary key.
-- Safe to run again, and safe to run after the application has started.
-- No existing table is changed. The procedure prepare_academic_year is replaced: it now
-- also copies the fee structures. Do not run 005 again after this, it has the old version.

DROP PROCEDURE IF EXISTS add_constraint_if_missing;
DROP PROCEDURE IF EXISTS check_earlier_scripts;

DELIMITER $$

-- Stops the script if 008 has not been run yet
CREATE PROCEDURE check_earlier_scripts()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE()
          AND table_name = 'student_academic_mapping'
          AND constraint_name = 'fk_student_academic_mapping_section'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Please run 008_student_registration.sql first. Nothing was changed.';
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

-- The fees a school charges: tuition, maintenance, activity. Every school has its own.
-- charge_frequency: YEARLY (once per year label, also in a college with two semesters)
-- or SEMESTER (once per academic_years row).

CREATE TABLE IF NOT EXISTS fee_types (
    id                   BIGINT         NOT NULL AUTO_INCREMENT,
    school_id            BIGINT         NOT NULL,
    fee_name             VARCHAR(100)   NOT NULL,
    charge_frequency     VARCHAR(20)    NOT NULL,
    status               VARCHAR(20)    NOT NULL,
    created_by           BIGINT         NOT NULL,
    created_at           DATETIME(6)    NOT NULL,
    modified_by          BIGINT         NULL,
    updated_at           DATETIME(6)    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_fee_types_school_name (school_id, fee_name)
);

-- A named set of fees for one class: "Class 5 fees". A class can have more than one,
-- for example a second one for transport that only some students get. The class belongs
-- to one academic year, so the structure does too.

CREATE TABLE IF NOT EXISTS fee_structures (
    id                   BIGINT         NOT NULL AUTO_INCREMENT,
    school_id            BIGINT         NOT NULL,
    class_id             BIGINT         NOT NULL,
    structure_name       VARCHAR(100)   NOT NULL,
    status               VARCHAR(20)    NOT NULL,
    created_by           BIGINT         NOT NULL,
    created_at           DATETIME(6)    NOT NULL,
    modified_by          BIGINT         NULL,
    updated_at           DATETIME(6)    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_fee_structures_class_name (class_id, structure_name)
);

-- The amounts of a structure. A fee that was taken out stays as INACTIVE.

CREATE TABLE IF NOT EXISTS fee_structure_items (
    id                   BIGINT         NOT NULL AUTO_INCREMENT,
    fee_structure_id     BIGINT         NOT NULL,
    fee_type_id          BIGINT         NOT NULL,
    amount               DECIMAL(12, 2) NOT NULL,
    due_date             DATE           NOT NULL,
    status               VARCHAR(20)    NOT NULL,
    created_by           BIGINT         NOT NULL,
    created_at           DATETIME(6)    NOT NULL,
    modified_by          BIGINT         NULL,
    updated_at           DATETIME(6)    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_fee_structure_items_type (fee_structure_id, fee_type_id)
);

-- What a student owes: one row per fee.
--   charge_period     the year label for a YEARLY fee, the year name for a SEMESTER fee.
--                     The unique key on it makes a double charge impossible.
--   structure_amount  the amount of the structure
--   amount            what this student has to pay, less for a concession
--   paid_amount       sum of fee_payments, changed only together with them
--   status            ACTIVE or CANCELLED

CREATE TABLE IF NOT EXISTS student_fees (
    id                   BIGINT         NOT NULL AUTO_INCREMENT,
    school_id            BIGINT         NOT NULL,
    student_id           BIGINT         NOT NULL,
    academic_year_id     BIGINT         NOT NULL,
    fee_structure_id     BIGINT         NOT NULL,
    fee_type_id          BIGINT         NOT NULL,
    charge_period        VARCHAR(50)    NOT NULL,
    structure_amount     DECIMAL(12, 2) NOT NULL,
    amount               DECIMAL(12, 2) NOT NULL,
    paid_amount          DECIMAL(12, 2) NOT NULL DEFAULT 0,
    due_date             DATE           NOT NULL,
    note                 VARCHAR(300)   NULL,
    status               VARCHAR(20)    NOT NULL,
    created_by           BIGINT         NOT NULL,
    created_at           DATETIME(6)    NOT NULL,
    modified_by          BIGINT         NULL,
    updated_at           DATETIME(6)    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_student_fees_period (student_id, fee_type_id, charge_period)
);

-- Money received. Rows are never changed. A payment for several fees has one row per
-- fee, all with the same receipt number. academic_year_id is the year it was paid in.

CREATE TABLE IF NOT EXISTS fee_payments (
    id                   BIGINT         NOT NULL AUTO_INCREMENT,
    school_id            BIGINT         NOT NULL,
    student_fee_id       BIGINT         NOT NULL,
    academic_year_id     BIGINT         NOT NULL,
    receipt_number       BIGINT         NOT NULL,
    amount               DECIMAL(12, 2) NOT NULL,
    payment_date         DATE           NOT NULL,
    payment_mode         VARCHAR(20)    NOT NULL,
    reference_number     VARCHAR(100)   NULL,
    created_by           BIGINT         NOT NULL,
    created_at           DATETIME(6)    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_fee_payments_receipt (school_id, receipt_number, student_fee_id)
);

-- The last receipt number of each school, so that every school counts 1, 2, 3

CREATE TABLE IF NOT EXISTS fee_receipt_counters (
    school_id            BIGINT         NOT NULL,
    last_number          BIGINT         NOT NULL,
    PRIMARY KEY (school_id)
);


-- 2. Rules between the tables

CALL add_constraint_if_missing('fee_types', 'fk_fee_types_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('fee_structures', 'fk_fee_structures_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('fee_structures', 'fk_fee_structures_class',
    'FOREIGN KEY (class_id) REFERENCES school_classes (id)');
CALL add_constraint_if_missing('fee_structure_items', 'fk_fee_structure_items_structure',
    'FOREIGN KEY (fee_structure_id) REFERENCES fee_structures (id)');
CALL add_constraint_if_missing('fee_structure_items', 'fk_fee_structure_items_type',
    'FOREIGN KEY (fee_type_id) REFERENCES fee_types (id)');
CALL add_constraint_if_missing('student_fees', 'fk_student_fees_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('student_fees', 'fk_student_fees_student',
    'FOREIGN KEY (student_id) REFERENCES students (id)');
CALL add_constraint_if_missing('student_fees', 'fk_student_fees_year',
    'FOREIGN KEY (academic_year_id) REFERENCES academic_years (id)');
CALL add_constraint_if_missing('student_fees', 'fk_student_fees_structure',
    'FOREIGN KEY (fee_structure_id) REFERENCES fee_structures (id)');
CALL add_constraint_if_missing('student_fees', 'fk_student_fees_type',
    'FOREIGN KEY (fee_type_id) REFERENCES fee_types (id)');
CALL add_constraint_if_missing('fee_payments', 'fk_fee_payments_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('fee_payments', 'fk_fee_payments_student_fee',
    'FOREIGN KEY (student_fee_id) REFERENCES student_fees (id)');
CALL add_constraint_if_missing('fee_payments', 'fk_fee_payments_year',
    'FOREIGN KEY (academic_year_id) REFERENCES academic_years (id)');
CALL add_constraint_if_missing('fee_receipt_counters', 'fk_fee_receipt_counters_school',
    'FOREIGN KEY (school_id) REFERENCES schools (id)');
CALL add_constraint_if_missing('student_fees', 'ck_student_fees_paid',
    'CHECK (paid_amount >= 0 AND paid_amount <= amount)');


-- 3. The module that controls who may manage fees. Nothing happens if it is there already.

INSERT INTO modules (module_key, module_name, status)
SELECT 'FEE_MGMT', 'Fee Management', 'ACTIVE'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM modules WHERE module_key = 'FEE_MGMT');

DROP PROCEDURE check_earlier_scripts;
DROP PROCEDURE add_constraint_if_missing;


-- 4. The next academic year also gets the fee structures. Called as before.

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
        (school_id, academic_year_id, class_name, display_order, section_capacity,
         status, created_by, created_at, updated_at)
    SELECT school_id, v_new_year, class_name, display_order, section_capacity,
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM school_classes
    WHERE academic_year_id = v_old_year AND status = 'ACTIVE';

    INSERT INTO class_sections
        (school_id, class_id, section_name, room, status, created_by, created_at, updated_at)
    SELECT s.school_id, new_class.id, s.section_name, s.room,
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM class_sections s
    INNER JOIN school_classes old_class
        ON old_class.id = s.class_id AND old_class.academic_year_id = v_old_year
    INNER JOIN school_classes new_class
        ON new_class.academic_year_id = v_new_year AND new_class.class_name = old_class.class_name
    WHERE s.status = 'ACTIVE';

    INSERT INTO subjects
        (school_id, academic_year_id, subject_name, subject_code, department,
         status, created_by, created_at, updated_at)
    SELECT school_id, v_new_year, subject_name, subject_code, department,
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM subjects
    WHERE academic_year_id = v_old_year AND status = 'ACTIVE';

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
    INNER JOIN fee_structures new_structure
        ON new_structure.class_id = new_class.id AND new_structure.structure_name = f.structure_name
    WHERE i.status = 'ACTIVE';

    COMMIT;

    SELECT y.year_name, y.year_label, y.status,
           (SELECT COUNT(*) FROM school_classes WHERE academic_year_id = y.id) AS classes,
           (SELECT COUNT(*) FROM class_sections s INNER JOIN school_classes c ON c.id = s.class_id
            WHERE c.academic_year_id = y.id) AS sections,
           (SELECT COUNT(*) FROM subjects WHERE academic_year_id = y.id) AS subjects,
           (SELECT COUNT(*) FROM fee_structures f INNER JOIN school_classes c ON c.id = f.class_id
            WHERE c.academic_year_id = y.id) AS fee_structures
    FROM academic_years y
    WHERE y.id = v_new_year;
END$$

DELIMITER ;


-- To let a school use the module, record the purchase (14 is the id of the school in the
-- schools table), then select it for a role with PUT /api/v1/school-roles/{roleId}/modules:
--
--   INSERT INTO school_module_mapping (school_id, module_id, status)
--   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'FEE_MGMT';
