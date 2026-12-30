package com.example.evergreenschool.repository;


import com.example.evergreenschool.entity.School;
import com.example.evergreenschool.repository.projection.SchoolSetupProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SchoolRepository extends JpaRepository<School, Long> {

    Page<School> findAllBy(Pageable pageable);

    // Spring Data opens a transaction for these two, which costs three more calls to
    // MySQL. One query needs none; inside a transaction they still take part in it.

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    Optional<School> findById(Long id);

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    boolean existsById(Long id);

    @Modifying
    @Query(value = """
        UPDATE schools
        SET deleted_at = CURRENT_TIMESTAMP(6), status = 'INACTIVE'
        WHERE id = :id AND deleted_at IS NULL
        """, nativeQuery = true)
    int softDeleteById(@Param("id") Long id);


    // Changes that must see each other wait here for one another: holidays with leave
    // requests (see also lockApplicant), and two changes of supervisors

    @Query(value = """
        SELECT id FROM schools
        WHERE id = :id AND deleted_at IS NULL
        FOR UPDATE
        """, nativeQuery = true)
    Optional<Long> lockSchool(@Param("id") Long id);


    // How far the setup of each school is, in one query for a whole page of schools.
    // The principal is the user with the fixed role Super Admin.

    @Query(value = """
        SELECT
            s.id AS schoolId,
            CASE
                WHEN EXISTS(
                    SELECT 1
                    FROM school_roles r
                    INNER JOIN user_role_mapping urm
                        ON urm.role_id = r.id
                        AND urm.status = 'ACTIVE'
                    INNER JOIN users u
                        ON u.id = urm.user_id
                        AND u.school_id = s.id
                        AND u.status <> 'DELETED'
                    WHERE r.school_id = s.id
                        AND r.role_name = 'Super Admin'
                ) THEN 'COMPLETE'
                WHEN EXISTS(
                    SELECT 1
                    FROM school_roles r
                    INNER JOIN role_module_mapping rmm
                        ON rmm.role_id = r.id
                        AND rmm.status = 'ACTIVE'
                    INNER JOIN school_module_mapping sm
                        ON sm.id = rmm.school_module_mapping_id
                        AND sm.school_id = s.id
                        AND sm.status = 'ACTIVE'
                    INNER JOIN modules m
                        ON m.id = sm.module_id
                        AND m.status = 'ACTIVE'
                    WHERE r.school_id = s.id
                        AND r.role_name = 'Super Admin'
                ) THEN 'PRINCIPAL_MISSING'
                ELSE 'MODULES_MISSING'
            END AS setupStatus
        FROM schools s
        WHERE s.id IN (:schoolIds)
        """, nativeQuery = true)
    List<SchoolSetupProjection> findSetupStatuses(
            @Param("schoolIds") Collection<Long> schoolIds);
}
