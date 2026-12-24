package com.example.evergreenschool.repository;


import com.example.evergreenschool.entity.School;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SchoolRepository extends JpaRepository<School, Long> {

    Optional<School> findBySchoolId(String schoolId);

    boolean existsBySchoolId(String schoolId);

    boolean existsByEmail(String email);

    boolean existsByEmailAndIdNot(String email, Long id);

    Page<School> findAllBy(Pageable pageable);

    @Modifying
    @Query(value = """
        UPDATE schools
        SET deleted_at = CURRENT_TIMESTAMP(6), status = 'INACTIVE'
        WHERE id = :id AND deleted_at IS NULL
        """, nativeQuery = true)
    int softDeleteById(@Param("id") Long id);
}

