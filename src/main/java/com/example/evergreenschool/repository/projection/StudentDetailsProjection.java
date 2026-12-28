package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.BloodGroup;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StudentRecordStatus;
import com.example.evergreenschool.domain.StudentStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

public interface StudentDetailsProjection {

    Long getId();

    Long getSchoolId();

    String getAdmissionNumber();

    LocalDate getAdmissionDate();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    Gender getGender();

    LocalDate getDateOfBirth();

    BloodGroup getBloodGroup();

    String getMobile();

    String getEmail();

    String getAddress();

    String getPreviousSchoolName();

    StudentStatus getStatus();

    LocalDateTime getCreatedAt();

    LocalDateTime getUpdatedAt();

    Long getAcademicYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    Long getClassId();

    String getClassName();

    String getSectionName();

    String getRollNumber();

    StudentRecordStatus getMappingStatus();
}
