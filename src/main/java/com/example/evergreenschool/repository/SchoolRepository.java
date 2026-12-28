package com.example.evergreenschool.repository;


import com.example.evergreenschool.entity.School;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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
}
