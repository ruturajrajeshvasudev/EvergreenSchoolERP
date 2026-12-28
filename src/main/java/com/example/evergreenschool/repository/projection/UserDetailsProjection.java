package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.EmploymentStatus;
import com.example.evergreenschool.domain.EmploymentType;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StaffType;
import com.example.evergreenschool.domain.UserStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

public interface UserDetailsProjection {

    Long getId();

    Long getSchoolId();

    String getFirstName();

    String getLastName();

    String getUsername();

    String getEmail();

    String getMobile();

    Gender getGender();

    LocalDate getDateOfBirth();

    String getAddress();

    String getEmployeeCode();

    String getDepartment();

    String getDesignation();

    StaffType getStaffType();

    EmploymentType getEmploymentType();

    LocalDate getJoiningDate();

    LocalDate getRelievingDate();

    Long getReportingManagerId();

    EmploymentStatus getEmploymentStatus();

    String getEmergencyContactName();

    String getEmergencyContactNumber();

    UserStatus getStatus();

    LocalDateTime getLastLogin();

    Long getCreatedBy();

    LocalDateTime getCreatedAt();

    Long getModifiedBy();

    LocalDateTime getUpdatedAt();

    // A JSON list, see UserRepository.ROLES
    String getRoles();
}
