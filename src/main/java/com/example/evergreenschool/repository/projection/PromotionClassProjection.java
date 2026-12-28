package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.PromotionStatus;
import com.example.evergreenschool.domain.UserStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One class: everything that decides who may promote it, and to which year.
 */
public interface PromotionClassProjection {

    Long getClassId();

    String getClassName();

    String getSectionName();

    Long getAcademicYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    // 1 if the school has purchased STUDENT_MGMT
    Integer getStudentsEnabled();

    Long getClassTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();

    PromotionStatus getPromotionStatus();

    LocalDateTime getRequestedAt();

    String getRequestedByFirstName();

    String getRequestedByLastName();

    LocalDateTime getDecidedAt();

    String getDecidedByFirstName();

    String getDecidedByLastName();

    String getNote();

    // Null when the next year is not prepared yet
    Long getNextYearId();

    String getNextYearName();

    AcademicYearStatus getNextYearStatus();

    // The latest exam with locked marks
    Long getExamId();

    String getExamName();

    LocalDate getExamEndDate();

    Integer getOpenExams();
}
