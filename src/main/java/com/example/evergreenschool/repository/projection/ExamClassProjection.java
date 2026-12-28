package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamStatus;
import com.example.evergreenschool.domain.UserStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One class in one exam: everything that decides who may do what.
 */
public interface ExamClassProjection {

    Long getExamId();

    String getExamName();

    LocalDate getStartDate();

    LocalDate getEndDate();

    ExamStatus getExamStatus();

    Long getAcademicYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    Long getClassId();

    String getClassName();

    String getSectionName();

    ExamClassStatus getClassStatus();

    LocalDateTime getLockedAt();

    LocalDateTime getReopenedAt();

    Long getClassTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();
}
