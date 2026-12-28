package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.StudentStatus;

import java.math.BigDecimal;

public interface StudentDuesProjection {

    Long getStudentId();

    String getAdmissionNumber();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    StudentStatus getStatus();

    Long getClassId();

    String getClassName();

    String getSectionName();

    BigDecimal getTotalAmount();

    BigDecimal getPaidAmount();

    BigDecimal getPreviousDues();
}
