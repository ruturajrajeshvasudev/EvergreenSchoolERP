package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StudentStatus;

import java.time.LocalDate;

public interface StudentSummaryProjection {

    Long getId();

    String getAdmissionNumber();

    LocalDate getAdmissionDate();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    Gender getGender();

    StudentStatus getStatus();

    Long getAcademicYearId();

    Long getClassId();

    String getClassName();

    String getSectionName();

    String getRollNumber();

    String getGuardianName();

    String getGuardianMobile();
}
