package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.SchoolClass;
import com.example.evergreenschool.repository.projection.AcademicStateProjection;
import com.example.evergreenschool.repository.projection.SchoolClassProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface SchoolClassRepository
        extends Repository<SchoolClass, Long> {

    // One row per class and section. No rows means that the year does not exist. A
    // year without classes gives one row with a null ID.

    @Query(value = """
            SELECT
                c.id,
                y.id AS academicYearId,
                c.class_name AS className,
                c.section_name AS sectionName,
                c.room,
                c.display_order AS displayOrder,
                c.section_capacity AS sectionCapacity,
                c.status,
                u.id AS teacherId,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.status AS teacherStatus
            FROM academic_years y
            LEFT JOIN school_classes c
                ON c.academic_year_id = y.id
            LEFT JOIN users u
                ON u.id = c.class_teacher_id
            WHERE y.school_id = :schoolId
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            ORDER BY c.display_order, c.class_name, c.section_name
            """, nativeQuery = true)
    List<SchoolClassProjection> findByYear(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // Inserts nothing if the year is archived or belongs to another school, if the class
    // would have a row without a section next to rows with one, or if the class teacher
    // cannot be selected. The year is locked and "other" is read with a lock, so that of
    // two rows saved at the same moment the second one sees the first.

    @Modifying
    @Query(value = """
            INSERT INTO school_classes (
                school_id,
                academic_year_id,
                class_name,
                section_name,
                room,
                display_order,
                section_capacity,
                class_teacher_id,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                y.school_id,
                y.id,
                :className,
                :sectionName,
                :room,
                :displayOrder,
                :sectionCapacity,
                :classTeacherId,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM academic_years y
            WHERE y.id = :yearId
                AND y.school_id = :schoolId
                AND y.status <> 'ARCHIVED'
                AND NOT EXISTS (
                    SELECT 1
                    FROM school_classes other
                    WHERE other.academic_year_id = y.id
                        AND other.class_name = :className
                        AND other.status = 'ACTIVE'
                        AND (other.section_name IS NULL) <> (:sectionName IS NULL)
                    FOR SHARE
                )
                AND (:classTeacherId IS NULL OR EXISTS (
                    SELECT 1
                    FROM users u
                    WHERE u.id = :classTeacherId
                        AND u.school_id = y.school_id
                        AND
            """ + SubjectRepository.CAN_TEACH + """
                ))
            FOR UPDATE OF y
            """, nativeQuery = true)
    int createClass(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId,
            @Param("className") String className,
            @Param("sectionName") String sectionName,
            @Param("room") String room,
            @Param("displayOrder") Integer displayOrder,
            @Param("sectionCapacity") Integer sectionCapacity,
            @Param("classTeacherId") Long classTeacherId,
            @Param("userId") Long userId
    );


    // Changes nothing if the year is archived, or for the same reasons as above. A class
    // teacher who left can stay, so that the rest can still be corrected.

    @Modifying
    @Query(value = """
            UPDATE school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            LEFT JOIN school_classes other
                ON other.academic_year_id = c.academic_year_id
                AND other.class_name = :className
                AND other.id <> c.id
                AND other.status = 'ACTIVE'
                AND (other.section_name IS NULL) <> (:sectionName IS NULL)
            SET
                c.class_name = :className,
                c.section_name = :sectionName,
                c.room = :room,
                c.display_order = :displayOrder,
                c.section_capacity = :sectionCapacity,
                c.class_teacher_id = :classTeacherId,
                c.status = :status,
                c.modified_by = :userId,
                c.updated_at = CURRENT_TIMESTAMP(6)
            WHERE c.id = :classId
                AND c.school_id = :schoolId
                AND y.status <> 'ARCHIVED'
                AND (:status = 'INACTIVE' OR other.id IS NULL)
                AND (:classTeacherId IS NULL OR c.class_teacher_id = :classTeacherId OR EXISTS (
                    SELECT 1
                    FROM users u
                    WHERE u.id = :classTeacherId
                        AND u.school_id = c.school_id
                        AND
            """ + SubjectRepository.CAN_TEACH + """
                ))
            """, nativeQuery = true)
    int updateClass(
            @Param("schoolId") Long schoolId,
            @Param("classId") Long classId,
            @Param("className") String className,
            @Param("sectionName") String sectionName,
            @Param("room") String room,
            @Param("displayOrder") Integer displayOrder,
            @Param("sectionCapacity") Integer sectionCapacity,
            @Param("classTeacherId") Long classTeacherId,
            @Param("status") String status,
            @Param("userId") Long userId
    );


    // Changes nothing if the year is archived, if the class is inactive, or if the
    // teacher cannot be selected

    @Modifying
    @Query(value = """
            UPDATE school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            INNER JOIN users u
                ON u.id = :teacherId
                AND u.school_id = c.school_id
            SET
                c.class_teacher_id = u.id,
                c.modified_by = :userId,
                c.updated_at = CURRENT_TIMESTAMP(6)
            WHERE c.id = :classId
                AND c.school_id = :schoolId
                AND c.status = 'ACTIVE'
                AND y.status <> 'ARCHIVED'
                AND
            """ + SubjectRepository.CAN_TEACH, nativeQuery = true)
    int assignClassTeacher(
            @Param("schoolId") Long schoolId,
            @Param("classId") Long classId,
            @Param("teacherId") Long teacherId,
            @Param("userId") Long userId
    );


    // Used only to explain why nothing was saved. A class of another school is left out.

    @Query(value = """
            SELECT
                y.status AS yearStatus,
                c.status AS classStatus
            FROM school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            WHERE c.id IN (:classIds)
                AND c.school_id = :schoolId
            """, nativeQuery = true)
    List<AcademicStateProjection> findStates(
            @Param("schoolId") Long schoolId,
            @Param("classIds") Collection<Long> classIds
    );


    // Used only to explain why nothing was saved. Counts the user if they can be the
    // class teacher, or already are the one of this class.

    @Query(value = """
            SELECT COUNT(*)
            FROM users u
            WHERE u.id = :teacherId
                AND u.school_id = :schoolId
                AND (
                    EXISTS (
                        SELECT 1
                        FROM school_classes c
                        WHERE c.id = :classId
                            AND c.class_teacher_id = u.id
                    )
                    OR (
            """ + SubjectRepository.CAN_TEACH + """
                ))
            """, nativeQuery = true)
    int countSelectableTeacher(
            @Param("schoolId") Long schoolId,
            @Param("teacherId") Long teacherId,
            @Param("classId") Long classId
    );
}
