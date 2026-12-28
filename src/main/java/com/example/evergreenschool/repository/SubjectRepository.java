package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.Subject;
import com.example.evergreenschool.repository.projection.AcademicStateProjection;
import com.example.evergreenschool.repository.projection.SubjectProjection;
import com.example.evergreenschool.repository.projection.TeacherOptionProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SubjectRepository
        extends Repository<Subject, Long> {

    // Who can be a teacher: active staff, except those marked as non-teaching. Role
    // names are free text and a role is optional, so they are not used here.

    String CAN_TEACH = """
            u.status = 'ACTIVE'
                AND (u.staff_type IS NULL OR u.staff_type <> 'NON_TEACHING')
            """;

    String SUBJECT = """
            SELECT
                b.id,
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                b.subject_name AS subjectName,
                b.subject_code AS subjectCode,
                b.department,
                b.status,
                u.id AS teacherId,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.status AS teacherStatus
            """;


    // The subjects of all active classes. No rows means that the year does not exist. A
    // year or class without subjects gives a row with a null ID.

    @Query(value = SUBJECT + """
            FROM academic_years y
            LEFT JOIN school_classes c
                ON c.academic_year_id = y.id
                AND c.status = 'ACTIVE'
            LEFT JOIN subjects b
                ON b.class_id = c.id
            LEFT JOIN users u
                ON u.id = b.teacher_id
            WHERE y.school_id = :schoolId
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            ORDER BY c.display_order, c.class_name, c.section_name,
                b.subject_name, b.subject_code
            """, nativeQuery = true)
    List<SubjectProjection> findByYear(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // What one teacher teaches in the current year

    @Query(value = SUBJECT + """
            FROM subjects b
            INNER JOIN school_classes c
                ON c.id = b.class_id
                AND c.status = 'ACTIVE'
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
                AND y.status = 'CURRENT'
            INNER JOIN users u
                ON u.id = b.teacher_id
            WHERE b.teacher_id = :teacherId
                AND b.school_id = :schoolId
                AND b.status = 'ACTIVE'
            ORDER BY c.display_order, c.class_name, c.section_name,
                b.subject_name, b.subject_code
            """, nativeQuery = true)
    List<SubjectProjection> findByTeacher(
            @Param("schoolId") Long schoolId,
            @Param("teacherId") Long teacherId
    );


    // The same for any user of the school. No rows means that the user does not exist
    // here. A user who teaches nothing gives one row with a null ID.

    @Query(value = SUBJECT + """
            FROM users u
            LEFT JOIN (
                subjects b
                INNER JOIN school_classes c
                    ON c.id = b.class_id
                    AND c.status = 'ACTIVE'
                INNER JOIN academic_years y
                    ON y.id = c.academic_year_id
                    AND y.status = 'CURRENT'
            )
                ON b.teacher_id = u.id
                AND b.school_id = u.school_id
                AND b.status = 'ACTIVE'
            WHERE u.id = :teacherId
                AND u.school_id = :schoolId
            ORDER BY c.display_order, c.class_name, c.section_name,
                b.subject_name, b.subject_code
            """, nativeQuery = true)
    List<SubjectProjection> findByTeacherId(
            @Param("schoolId") Long schoolId,
            @Param("teacherId") Long teacherId
    );


    @Query(value = """
            SELECT
                u.id,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.department
            FROM users u
            WHERE u.school_id = :schoolId
                AND
            """ + CAN_TEACH + """
            ORDER BY u.first_name, u.last_name, u.id
            """, nativeQuery = true)
    List<TeacherOptionProjection> findTeachers(
            @Param("schoolId") Long schoolId
    );


    // One subject per class. Skips a class that is inactive, in an archived year or of
    // another school, and every class if the teacher cannot be selected. So the caller
    // must check the number.

    @Modifying
    @Query(value = """
            INSERT INTO subjects (
                school_id,
                class_id,
                subject_name,
                subject_code,
                department,
                teacher_id,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                c.school_id,
                c.id,
                :subjectName,
                :subjectCode,
                :department,
                :teacherId,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            WHERE c.id IN (:classIds)
                AND c.school_id = :schoolId
                AND c.status = 'ACTIVE'
                AND y.status <> 'ARCHIVED'
                AND (:teacherId IS NULL OR EXISTS (
                    SELECT 1
                    FROM users u
                    WHERE u.id = :teacherId
                        AND u.school_id = c.school_id
                        AND
            """ + CAN_TEACH + """
                ))
            ORDER BY c.id
            """, nativeQuery = true)
    int createForClasses(
            @Param("schoolId") Long schoolId,
            @Param("classIds") Collection<Long> classIds,
            @Param("subjectName") String subjectName,
            @Param("subjectCode") String subjectCode,
            @Param("department") String department,
            @Param("teacherId") Long teacherId,
            @Param("userId") Long userId
    );


    // Changes nothing if the year is archived, if the subject would become active in an
    // inactive class, or if a new teacher cannot be selected. A teacher who left can
    // stay, so that the name can still be corrected.

    @Modifying
    @Query(value = """
            UPDATE subjects b
            INNER JOIN school_classes c
                ON c.id = b.class_id
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            SET
                b.subject_name = :subjectName,
                b.subject_code = :subjectCode,
                b.department = :department,
                b.teacher_id = :teacherId,
                b.status = :status,
                b.modified_by = :userId,
                b.updated_at = CURRENT_TIMESTAMP(6)
            WHERE b.id = :subjectId
                AND b.school_id = :schoolId
                AND y.status <> 'ARCHIVED'
                AND (:status = 'INACTIVE' OR c.status = 'ACTIVE')
                AND (:teacherId IS NULL OR b.teacher_id = :teacherId OR EXISTS (
                    SELECT 1
                    FROM users u
                    WHERE u.id = :teacherId
                        AND u.school_id = b.school_id
                        AND
            """ + CAN_TEACH + """
                ))
            """, nativeQuery = true)
    int updateSubject(
            @Param("schoolId") Long schoolId,
            @Param("subjectId") Long subjectId,
            @Param("subjectName") String subjectName,
            @Param("subjectCode") String subjectCode,
            @Param("department") String department,
            @Param("teacherId") Long teacherId,
            @Param("status") String status,
            @Param("userId") Long userId
    );


    // Changes nothing if the year is archived, if the subject or its class is inactive,
    // or if the teacher cannot be selected

    @Modifying
    @Query(value = """
            UPDATE subjects b
            INNER JOIN school_classes c
                ON c.id = b.class_id
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            INNER JOIN users u
                ON u.id = :teacherId
                AND u.school_id = b.school_id
            SET
                b.teacher_id = u.id,
                b.modified_by = :userId,
                b.updated_at = CURRENT_TIMESTAMP(6)
            WHERE b.id = :subjectId
                AND b.school_id = :schoolId
                AND b.status = 'ACTIVE'
                AND c.status = 'ACTIVE'
                AND y.status <> 'ARCHIVED'
                AND
            """ + CAN_TEACH, nativeQuery = true)
    int assignTeacher(
            @Param("schoolId") Long schoolId,
            @Param("subjectId") Long subjectId,
            @Param("teacherId") Long teacherId,
            @Param("userId") Long userId
    );


    // Used only to explain why nothing was saved

    @Query(value = """
            SELECT
                y.status AS yearStatus,
                c.status AS classStatus
            FROM subjects b
            INNER JOIN school_classes c
                ON c.id = b.class_id
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            WHERE b.id = :subjectId
                AND b.school_id = :schoolId
            """, nativeQuery = true)
    Optional<AcademicStateProjection> findState(
            @Param("schoolId") Long schoolId,
            @Param("subjectId") Long subjectId
    );
}
