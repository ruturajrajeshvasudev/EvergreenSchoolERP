package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.EmploymentStatus;
import com.example.evergreenschool.domain.EmploymentType;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StaffType;
import com.example.evergreenschool.domain.UserStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

public interface UserSummaryProjection {

    Long getId();

    Long getSchoolId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    String getUsername();

    String getEmail();

    String getMobile();

    Gender getGender();

    String getDepartment();

    String getDesignation();

    StaffType getStaffType();

    EmploymentType getEmploymentType();

    EmploymentStatus getEmploymentStatus();

    LocalDate getJoiningDate();

    Long getReportingManagerId();

    UserStatus getStatus();

    LocalDateTime getLastLogin();

    // A JSON list, see UserRepository.ROLES
    String getRoles();
}
