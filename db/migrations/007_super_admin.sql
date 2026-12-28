-- Super Admin role and supervisor, for schools that already exist (MySQL 8)
--
-- New schools do not need this: there the IT admin makes the Super Admin through the APIs.
--
-- Take a backup first, then run this after 005 and 006:
--   mysql -u root -p evergreen_school < db/migrations/007_super_admin.sql
--
-- The file itself changes no data and no table. It adds the procedure set_super_admin and
-- shows the users of every school that has no Super Admin yet. Only you know who the head
-- of each school is, so then run one line for each school:
--
--   CALL set_super_admin(14, 27);      -- schools.id, then users.id of the head
--
-- Safe to run again, both the file and the line.

DROP PROCEDURE IF EXISTS set_super_admin;

DELIMITER $$

-- 1. Makes the Super Admin role of the school, if it has none, with every module the
--    school has purchased. If the role was already there, its modules are left alone.
-- 2. Gives the user this role in place of their earlier roles. They report to nobody.
-- 3. Users of the school without a supervisor get this user as their supervisor.
--
-- If anything is wrong, nothing is changed.

CREATE PROCEDURE set_super_admin(IN p_school_id BIGINT, IN p_user_id BIGINT)
BEGIN
    DECLARE v_role_id BIGINT DEFAULT NULL;
    DECLARE v_moved INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    IF NOT EXISTS (
        SELECT 1 FROM users
        WHERE id = p_user_id AND school_id = p_school_id AND status = 'ACTIVE'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'This is not an active user of this school. Nothing was changed.';
    END IF;

    SELECT MAX(id) INTO v_role_id
    FROM school_roles
    WHERE school_id = p_school_id AND role_name = 'Super Admin';

    IF v_role_id IS NULL THEN

        INSERT INTO school_roles
            (school_id, role_name, status, created_by, created_at, modified_by, updated_at)
        VALUES
            (p_school_id, 'Super Admin', 'ACTIVE', p_user_id, CURRENT_TIMESTAMP(6),
             p_user_id, CURRENT_TIMESTAMP(6));

        SET v_role_id = LAST_INSERT_ID();

        INSERT INTO role_module_mapping
            (role_id, school_module_mapping_id, status, created_by, created_at, updated_at)
        SELECT v_role_id, id, 'ACTIVE', p_user_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
        FROM school_module_mapping
        WHERE school_id = p_school_id AND status = 'ACTIVE';

    ELSE
        -- A role the school made itself, for example "super admin"
        UPDATE school_roles
        SET role_name = 'Super Admin', status = 'ACTIVE'
        WHERE id = v_role_id;
    END IF;

    UPDATE user_role_mapping
    SET status = 'INACTIVE', modified_by = p_user_id, updated_at = CURRENT_TIMESTAMP(6)
    WHERE user_id = p_user_id AND status = 'ACTIVE' AND role_id <> v_role_id;

    INSERT INTO user_role_mapping
        (user_id, role_id, status, created_by, created_at, modified_by, updated_at)
    VALUES
        (p_user_id, v_role_id, 'ACTIVE', p_user_id, CURRENT_TIMESTAMP(6),
         p_user_id, CURRENT_TIMESTAMP(6))
    ON DUPLICATE KEY UPDATE
        status = 'ACTIVE', modified_by = p_user_id, updated_at = CURRENT_TIMESTAMP(6);

    -- Everybody who holds the role reports to nobody
    UPDATE users u
    INNER JOIN user_role_mapping urm
        ON urm.user_id = u.id AND urm.role_id = v_role_id AND urm.status = 'ACTIVE'
    SET u.reporting_manager_id = NULL;

    UPDATE users u
    LEFT JOIN user_role_mapping urm
        ON urm.user_id = u.id AND urm.role_id = v_role_id AND urm.status = 'ACTIVE'
    SET u.reporting_manager_id = p_user_id
    WHERE u.school_id = p_school_id
      AND u.status <> 'DELETED'
      AND u.reporting_manager_id IS NULL
      AND urm.id IS NULL;

    SET v_moved = ROW_COUNT();

    COMMIT;

    SELECT p_school_id AS school_id, p_user_id AS super_admin_user_id,
           v_role_id AS super_admin_role_id, v_moved AS users_given_this_supervisor;
END$$

DELIMITER ;


-- The users of every school that has no Super Admin user yet. The head is usually one of
-- those without a supervisor, who are listed first.

SELECT s.id AS school_id, s.school_name, u.id AS user_id, u.username,
       u.first_name, u.last_name, u.designation, u.reporting_manager_id AS supervisor_id,
       GROUP_CONCAT(r.role_name ORDER BY r.role_name SEPARATOR ', ') AS roles
FROM schools s
INNER JOIN users u
    ON u.school_id = s.id
    AND u.status = 'ACTIVE'
LEFT JOIN user_role_mapping urm
    ON urm.user_id = u.id
    AND urm.status = 'ACTIVE'
LEFT JOIN school_roles r
    ON r.id = urm.role_id
WHERE s.deleted_at IS NULL
  AND NOT EXISTS (
      SELECT 1
      FROM school_roles fixed_role
      INNER JOIN user_role_mapping holder
          ON holder.role_id = fixed_role.id
          AND holder.status = 'ACTIVE'
      INNER JOIN users head
          ON head.id = holder.user_id
          AND head.status = 'ACTIVE'
      WHERE fixed_role.school_id = s.id
        AND fixed_role.role_name = 'Super Admin'
  )
GROUP BY s.id, s.school_name, u.id, u.username, u.first_name, u.last_name,
         u.designation, u.reporting_manager_id
ORDER BY s.id, u.reporting_manager_id IS NOT NULL, u.id;
