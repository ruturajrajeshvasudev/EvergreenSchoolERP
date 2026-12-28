package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.Student;
import com.example.evergreenschool.repository.projection.StudentDetailsProjection;
import com.example.evergreenschool.repository.projection.StudentSummaryProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface StudentRepository extends JpaRepository<Student, Long> {

    // The student with one row per academic year. No rows means that the school
    // does not have this student.

    @Query(value = """
            SELECT
                st.id,
                st.school_id AS schoolId,
                st.admission_number AS admissionNumber,
                st.admission_date AS admissionDate,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                st.gender,
                st.date_of_birth AS dateOfBirth,
                st.blood_group AS bloodGroup,
                st.mobile,
                st.email,
                st.address,
                st.previous_school_name AS previousSchoolName,
                st.status,
                st.created_at AS createdAt,
                st.updated_at AS updatedAt,
                y.id AS academicYearId,
                y.year_name AS yearName,
                y.status AS yearStatus,
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                m.roll_number AS rollNumber,
                m.status AS mappingStatus
            FROM students st
            LEFT JOIN student_academic_mapping m
                ON m.student_id = st.id
            LEFT JOIN academic_years y
                ON y.id = m.academic_year_id
            LEFT JOIN school_classes c
                ON c.id = m.class_id
            WHERE st.id = :studentId
                AND st.school_id = :schoolId
            ORDER BY y.start_date DESC
            """, nativeQuery = true)
    List<StudentDetailsProjection> findDetails(
            @Param("studentId") Long studentId,
            @Param("schoolId") Long schoolId
    );


    // Without a year: every student, with the class of the current year if there is
    // one. With a year: only the students of that year.
    //
    // Without the index name MySQL reads the students of all schools, from the newest
    // backwards, until the page is full. That gets slower with every new school.

    String SELECTED_STUDENTS = """
            FROM students st FORCE INDEX FOR ORDER BY (idx_students_school)
            LEFT JOIN academic_years y
                ON y.school_id = st.school_id
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            LEFT JOIN student_academic_mapping m
                ON m.student_id = st.id
                AND m.academic_year_id = y.id
            """;

    String STUDENT_FILTERS = """
            WHERE st.school_id = :schoolId
                AND (:yearId IS NULL OR m.id IS NOT NULL)
                AND (:classId IS NULL OR m.class_id = :classId)
                AND (:status IS NULL OR st.status = :status)
                AND (:search IS NULL
                    OR st.admission_number LIKE :search ESCAPE '!'
                    OR CONCAT_WS(' ', st.first_name, st.middle_name, st.last_name)
                        LIKE :search ESCAPE '!')
            """;

    // How many students there are. The class matters only if a year or a class was
    // selected, so otherwise MySQL does not look it up for every student.

    String STUDENT_COUNT = """
            SELECT COUNT(*)
            FROM students st
            LEFT JOIN academic_years y
                ON (:yearId IS NOT NULL OR :classId IS NOT NULL)
                AND y.school_id = st.school_id
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            LEFT JOIN student_academic_mapping m
                ON m.student_id = st.id
                AND m.academic_year_id = y.id
            """ + STUDENT_FILTERS;

    @Query(value = """
            SELECT
                st.id,
                st.admission_number AS admissionNumber,
                st.admission_date AS admissionDate,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                st.gender,
                st.status,
                m.academic_year_id AS academicYearId,
                m.class_id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                m.roll_number AS rollNumber,
                g.guardian_name AS guardianName,
                g.mobile AS guardianMobile
            """ + SELECTED_STUDENTS + """
            LEFT JOIN school_classes c
                ON c.id = m.class_id
            LEFT JOIN student_guardians g
                ON g.student_id = st.id
                AND g.is_primary_contact = TRUE
                AND g.status = 'ACTIVE'
            """ + STUDENT_FILTERS + """
            ORDER BY st.id DESC
            """,
            countQuery = STUDENT_COUNT,
            nativeQuery = true)
    Page<StudentSummaryProjection> findStudents(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId,
            @Param("classId") Long classId,
            @Param("status") String status,
            @Param("search") String search,
            Pageable pageable
    );


    // Also makes two updates of the same student wait for each other

    @Modifying
    @Query(value = """
            UPDATE students
            SET
                admission_number = :admissionNumber,
                admission_date = :admissionDate,
                first_name = :firstName,
                middle_name = :middleName,
                last_name = :lastName,
                gender = :gender,
                date_of_birth = :dateOfBirth,
                blood_group = :bloodGroup,
                mobile = :mobile,
                email = :email,
                address = :address,
                previous_school_name = :previousSchoolName,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :studentId
                AND school_id = :schoolId
            """, nativeQuery = true)
    int updateDetails(
            @Param("studentId") Long studentId,
            @Param("schoolId") Long schoolId,
            @Param("admissionNumber") String admissionNumber,
            @Param("admissionDate") LocalDate admissionDate,
            @Param("firstName") String firstName,
            @Param("middleName") String middleName,
            @Param("lastName") String lastName,
            @Param("gender") String gender,
            @Param("dateOfBirth") LocalDate dateOfBirth,
            @Param("bloodGroup") String bloodGroup,
            @Param("mobile") String mobile,
            @Param("email") String email,
            @Param("address") String address,
            @Param("previousSchoolName") String previousSchoolName,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE students
            SET
                status = :status,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :studentId
                AND school_id = :schoolId
            """, nativeQuery = true)
    int updateStatus(
            @Param("studentId") Long studentId,
            @Param("schoolId") Long schoolId,
            @Param("status") String status,
            @Param("userId") Long userId
    );
}
