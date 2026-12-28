package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.StudentFeeStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface StudentFeeProjection {

    Long getStudentId();

    String getAdmissionNumber();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    Long getId();

    Long getAcademicYearId();

    String getYearName();

    String getChargePeriod();

    Integer getPreviousYear();

    Long getFeeStructureId();

    Long getFeeTypeId();

    String getFeeName();

    BigDecimal getStructureAmount();

    BigDecimal getAmount();

    BigDecimal getPaidAmount();

    LocalDate getDueDate();

    String getNote();

    StudentFeeStatus getStatus();
}
