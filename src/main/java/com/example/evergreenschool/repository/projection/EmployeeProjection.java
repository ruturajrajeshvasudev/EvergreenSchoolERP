package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.StaffType;

import java.time.LocalDate;

public interface EmployeeProjection {

    Long getId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    String getDepartment();

    String getDesignation();

    StaffType getStaffType();

    LocalDate getJoiningDate();

    LocalDate getRelievingDate();
}
