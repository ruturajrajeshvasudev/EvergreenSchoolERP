-- Every school_id column holds the primary key of the schools table (MySQL 8)
--
-- Before: users, school_roles, school_module_mapping and the academic tables held
-- schools.school_id, such as 'SCH-XXXXXXXXXX'. That is an optional field.
-- After: they hold schools.id, as a BIGINT. schools.school_id links nothing.
--
-- Stop the backend and take a backup first. Then run this, after 001 to 004:
--   mysql -u root -p evergreen_school < db/migrations/005_school_primary_key.sql
--
-- If the school of even one row is not certain, it lists those rows and stops
-- before changing anything. Correct them as described in step 1, and run it again.
-- Safe to run again. On a new, empty database it only adds the rules and procedures.
--
-- The old values stay in the table school_id_conversion. Drop it when you no longer
-- need them. Everybody can stay logged in.


-- 1. Find the school of every row
--
-- A value is accepted if it can mean only one school: the only one with that
-- school_id, or the only one with that primary key. For a row that is listed,
-- either delete it, or write 'ID-' and the primary key of its school into it:
--
--   UPDATE users SET school_id = 'ID-14' WHERE id = 7;

CREATE TABLE IF NOT EXISTS school_id_conversion (
    table_name    VARCHAR(64)  NOT NULL,
    row_id        BIGINT       NOT NULL,
    old_value     VARCHAR(255) NOT NULL,
    new_school_id BIGINT       NULL,
    matched_by    VARCHAR(20)  NOT NULL,
    converted_at  DATETIME(6)  NULL,
    PRIMARY KEY (table_name, row_id)
);

DROP PROCEDURE IF EXISTS run_sql;
DROP PROCEDURE IF EXISTS is_text_school_id;
DROP PROCEDURE IF EXISTS find_schools;
DROP PROCEDURE IF EXISTS change_school_ids;
DROP PROCEDURE IF EXISTS change_column_type;
DROP PROCEDURE IF EXISTS convert_school_ids;
DROP PROCEDURE IF EXISTS add_school_foreign_key;

DELIMITER $$

CREATE PROCEDURE run_sql(IN p_sql TEXT)
BEGIN
    SET @ddl = p_sql;
    PREPARE statement FROM @ddl;
    EXECUTE statement;
    DEALLOCATE PREPARE statement;
END$$

-- False for a table that is already converted
CREATE PROCEDURE is_text_school_id(IN p_table VARCHAR(64), OUT p_is_text BOOLEAN)
BEGIN
    SET p_is_text = EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = p_table
          AND column_name = 'school_id' AND data_type <> 'bigint');
END$$

CREATE PROCEDURE find_schools(IN p_table VARCHAR(64))
BEGIN
    CALL is_text_school_id(p_table, @is_text);

    IF @is_text THEN
        CALL run_sql(CONCAT('
            INSERT INTO school_id_conversion
                (table_name, row_id, old_value, new_school_id, matched_by)
            SELECT ''', p_table, ''', found.id, found.old_value,
                   IF(found.schools = 1, found.school, NULL),
                   CASE WHEN found.schools = 0 THEN ''NO SCHOOL''
                        WHEN found.schools > 1 THEN ''SEVERAL SCHOOLS''
                        WHEN found.by_code = 1 THEN ''school_id''
                        ELSE ''primary key'' END
            FROM (
                SELECT t.id, t.school_id AS old_value, COUNT(s.id) AS schools,
                       MIN(s.id) AS school,
                       MAX(CONVERT(s.school_id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci
                           = CONVERT(t.school_id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci) AS by_code
                FROM ', p_table, ' t
                LEFT JOIN schools s
                    ON IF(t.school_id REGEXP ''^ID-[0-9]+$'',
                          CONVERT(CONCAT(''ID-'', s.id) USING utf8mb4) COLLATE utf8mb4_0900_ai_ci
                              = CONVERT(t.school_id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci,
                          CONVERT(s.school_id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci
                              = CONVERT(t.school_id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci
                          OR CONVERT(s.id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci
                              = CONVERT(t.school_id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci)
                WHERE t.school_id IS NOT NULL
                GROUP BY t.id, t.school_id
            ) found
            ON DUPLICATE KEY UPDATE new_school_id = VALUES(new_school_id)'));
    END IF;
END$$

-- With the prefix 'ID-', a stop halfway can never be misread by the next run
CREATE PROCEDURE change_school_ids(IN p_table VARCHAR(64))
BEGIN
    CALL is_text_school_id(p_table, @is_text);

    IF @is_text THEN
        CALL run_sql(CONCAT('
            UPDATE ', p_table, ' t
            INNER JOIN school_id_conversion c
                ON c.table_name = ''', p_table, ''' AND c.row_id = t.id
            SET t.school_id = CONCAT(''ID-'', c.new_school_id)
            WHERE t.school_id IS NOT NULL'));
    END IF;
END$$

CREATE PROCEDURE change_column_type(IN p_table VARCHAR(64), IN p_changes VARCHAR(255))
BEGIN
    CALL is_text_school_id(p_table, @is_text);

    IF @is_text THEN
        CALL run_sql(CONCAT('UPDATE ', p_table,
            ' SET school_id = SUBSTRING(school_id, 4) WHERE school_id LIKE ''ID-%'''));
        CALL run_sql(CONCAT('ALTER TABLE ', p_table, ' ', p_changes));
    END IF;
END$$

CREATE PROCEDURE convert_school_ids()
BEGIN
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    -- What an earlier run found but did not use
    DELETE FROM school_id_conversion WHERE converted_at IS NULL;

    CALL find_schools('users');
    CALL find_schools('school_roles');
    CALL find_schools('school_module_mapping');
    CALL find_schools('academic_years');
    CALL find_schools('school_classes');
    CALL find_schools('class_sections');
    CALL find_schools('subjects');

    IF EXISTS (SELECT 1 FROM school_id_conversion WHERE new_school_id IS NULL) THEN

        SELECT c.table_name, c.row_id, c.old_value, c.matched_by AS problem,
               COALESCE(u.username, r.role_name, m.module_key) AS row_name,
               (SELECT GROUP_CONCAT(s.id, ' = ', s.school_name ORDER BY s.id SEPARATOR '; ')
                FROM schools s
                WHERE CONVERT(s.school_id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci
                          = c.old_value COLLATE utf8mb4_0900_ai_ci
                   OR CONVERT(s.id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci
                          = c.old_value COLLATE utf8mb4_0900_ai_ci) AS possible_schools
        FROM school_id_conversion c
        LEFT JOIN users u ON c.table_name = 'users' AND u.id = c.row_id
        LEFT JOIN school_roles r ON c.table_name = 'school_roles' AND r.id = c.row_id
        LEFT JOIN school_module_mapping sm
            ON c.table_name = 'school_module_mapping' AND sm.id = c.row_id
        LEFT JOIN modules m ON m.id = sm.module_id
        WHERE c.new_school_id IS NULL
        ORDER BY c.table_name, c.row_id;

        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT =
            'Nothing was changed. The school of the rows listed above is not certain. See step 1.';
    END IF;

    -- Two old values can turn out to be the same school
    IF EXISTS (SELECT 1 FROM school_module_mapping sm INNER JOIN school_id_conversion c
                   ON c.table_name = 'school_module_mapping' AND c.row_id = sm.id
               GROUP BY c.new_school_id, sm.module_id HAVING COUNT(*) > 1)
       OR EXISTS (SELECT 1 FROM school_roles r INNER JOIN school_id_conversion c
                      ON c.table_name = 'school_roles' AND c.row_id = r.id
                  GROUP BY c.new_school_id, r.role_name HAVING COUNT(*) > 1) THEN

        SELECT 'school_module_mapping' AS table_name, c.new_school_id AS school,
               m.module_key AS same_value, GROUP_CONCAT(sm.id ORDER BY sm.id) AS row_ids
        FROM school_module_mapping sm
        INNER JOIN school_id_conversion c
            ON c.table_name = 'school_module_mapping' AND c.row_id = sm.id
        LEFT JOIN modules m ON m.id = sm.module_id
        GROUP BY c.new_school_id, sm.module_id, m.module_key HAVING COUNT(*) > 1
        UNION ALL
        SELECT 'school_roles', c.new_school_id, r.role_name, GROUP_CONCAT(r.id ORDER BY r.id)
        FROM school_roles r
        INNER JOIN school_id_conversion c
            ON c.table_name = 'school_roles' AND c.row_id = r.id
        GROUP BY c.new_school_id, r.role_name HAVING COUNT(*) > 1;

        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT =
            'Nothing was changed. A school has the module or role name listed above twice. Keep one.';
    END IF;

    -- 2. Convert the values: all of them or none

    START TRANSACTION;

    CALL change_school_ids('users');
    CALL change_school_ids('school_roles');
    CALL change_school_ids('school_module_mapping');
    CALL change_school_ids('academic_years');
    CALL change_school_ids('school_classes');
    CALL change_school_ids('class_sections');
    CALL change_school_ids('subjects');

    UPDATE school_id_conversion
    SET converted_at = CURRENT_TIMESTAMP(6)
    WHERE converted_at IS NULL;

    COMMIT;

    -- 3. Convert the columns

    CALL change_column_type('users', 'MODIFY school_id BIGINT NULL');
    CALL change_column_type('school_roles', 'MODIFY school_id BIGINT NOT NULL');
    CALL change_column_type('school_module_mapping', 'MODIFY school_id BIGINT NOT NULL');
    CALL change_column_type('academic_years', 'MODIFY school_id BIGINT NOT NULL,
        MODIFY current_school_id BIGINT
            GENERATED ALWAYS AS (IF(status = ''CURRENT'', school_id, NULL)) STORED');
    CALL change_column_type('school_classes', 'MODIFY school_id BIGINT NOT NULL');
    CALL change_column_type('class_sections', 'MODIFY school_id BIGINT NOT NULL');
    CALL change_column_type('subjects', 'MODIFY school_id BIGINT NOT NULL');
END$$

-- 4. The database itself refuses a school that does not exist. Classes, sections
--    and subjects take their school from the academic year, so they need no own rule.

CREATE PROCEDURE add_school_foreign_key(IN p_table VARCHAR(64))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE table_schema = DATABASE() AND table_name = p_table
          AND constraint_name = CONCAT('fk_', p_table, '_school')
    ) THEN
        CALL run_sql(CONCAT('ALTER TABLE ', p_table, ' ADD CONSTRAINT fk_', p_table,
            '_school FOREIGN KEY (school_id) REFERENCES schools (id)'));
    END IF;
END$$

DELIMITER ;

CALL convert_school_ids();

CALL add_school_foreign_key('users');
CALL add_school_foreign_key('school_roles');
CALL add_school_foreign_key('school_module_mapping');
CALL add_school_foreign_key('academic_years');

DROP PROCEDURE run_sql;
DROP PROCEDURE is_text_school_id;
DROP PROCEDURE find_schools;
DROP PROCEDURE change_school_ids;
DROP PROCEDURE change_column_type;
DROP PROCEDURE convert_school_ids;
DROP PROCEDURE add_school_foreign_key;

-- What was converted. Please check the rows matched by "primary key": their old
-- value was already a primary key and not a school_id.

SELECT c.table_name, c.old_value, c.matched_by, c.new_school_id, s.school_name, COUNT(*) AS row_count
FROM school_id_conversion c
INNER JOIN schools s ON s.id = c.new_school_id
GROUP BY c.table_name, c.old_value, c.matched_by, c.new_school_id, s.school_name
ORDER BY c.table_name, c.new_school_id;


-- 5. The change of academic year or semester, done by hand. There is no API for
--    it on purpose.
--
-- The first value is the id (primary key) of the school in the schools table.
--
-- Any time before it starts. Adds it as UPCOMING and copies the active classes,
-- sections and subjects of the current one into it:
--
--   CALL prepare_academic_year(14, '2026-2027', '2026-27',
--                            '2026-04-01', '2027-03-31', NULL);
--
-- The second name, '2026-27', is the year label. Give both semesters of a
-- college year the same one.
--
-- The last value can name an older one to copy from. A college copies the last
-- odd semester into the next odd semester, because the subjects are different:
--
--   CALL prepare_academic_year(14, '2027-28 Odd Semester', '2027-28',
--                            '2027-07-01', '2027-12-31', '2026-27 Odd Semester');
--
-- On the first day. Archives the current one and makes the new one CURRENT:
--
--   CALL switch_academic_year(14, '2026-2027');
--
-- A NEW SCHOOL needs both calls once, for its first year.
-- If anything is wrong, they stop with a message and change nothing.

DROP PROCEDURE IF EXISTS prepare_academic_year;
DROP PROCEDURE IF EXISTS switch_academic_year;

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

    COMMIT;

    SELECT y.year_name, y.year_label, y.status,
           (SELECT COUNT(*) FROM school_classes WHERE academic_year_id = y.id) AS classes,
           (SELECT COUNT(*) FROM class_sections s INNER JOIN school_classes c ON c.id = s.class_id
            WHERE c.academic_year_id = y.id) AS sections,
           (SELECT COUNT(*) FROM subjects WHERE academic_year_id = y.id) AS subjects
    FROM academic_years y
    WHERE y.id = v_new_year;
END$$

CREATE PROCEDURE switch_academic_year(
    IN p_school_id BIGINT, IN p_year_name VARCHAR(50))
BEGIN
    DECLARE v_admin_id BIGINT;
    DECLARE v_new_year BIGINT;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    SET v_admin_id = (SELECT id FROM users WHERE username = 'root' AND school_id IS NULL);
    SET v_new_year = (SELECT id FROM academic_years
                      WHERE school_id = p_school_id AND year_name = p_year_name
                        AND status = 'UPCOMING' FOR UPDATE);

    IF v_new_year IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'This school has no UPCOMING academic year with this name.';
    END IF;

    -- The old year first, because a school can never have two CURRENT years
    UPDATE academic_years
    SET status = 'ARCHIVED', modified_by = v_admin_id, updated_at = CURRENT_TIMESTAMP(6)
    WHERE school_id = p_school_id AND status = 'CURRENT';

    UPDATE academic_years
    SET status = 'CURRENT', modified_by = v_admin_id, updated_at = CURRENT_TIMESTAMP(6)
    WHERE id = v_new_year;

    COMMIT;

    SELECT year_name, year_label, start_date, end_date, status
    FROM academic_years
    WHERE school_id = p_school_id
    ORDER BY start_date DESC;
END$$

DELIMITER ;
