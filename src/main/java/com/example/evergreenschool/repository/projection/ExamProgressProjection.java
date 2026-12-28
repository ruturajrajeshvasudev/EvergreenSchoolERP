package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamStatus;
import com.example.evergreenschool.domain.UserStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * The exam on every row, with one row per class.
 */
public interface ExamProgressProjection {

    Long getExamId();

    String getExamName();

    String getDescription();

    LocalDate getStartDate();

    LocalDate getEndDate();

    ExamStatus getExamStatus();

    Long getAcademicYearId();

    String getYearName();

    Long getClassId();

    String getClassName();

    String getSectionName();

    ExamClassStatus getClassStatus();

    LocalDateTime getLockedAt();

    Long getClassTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();

    Integer getStudents();

    Integer getSubjects();

    // Students with complete marks, all subjects added up
    Integer getMarksEntered();
}
