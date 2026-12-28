package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.PromotionStatus;
import com.example.evergreenschool.domain.UserStatus;

import java.time.LocalDateTime;

/**
 * One class of a year. A year without classes has one row with a null classId.
 */
public interface PromotionSummaryProjection {

    Long getClassId();

    String getClassName();

    String getSectionName();

    Long getClassTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();

    PromotionStatus getPromotionStatus();

    LocalDateTime getRequestedAt();

    LocalDateTime getDecidedAt();

    Integer getStudents();

    Integer getAlreadyInNewYear();
}
