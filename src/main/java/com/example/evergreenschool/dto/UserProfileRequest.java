package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.EmploymentStatus;
import com.example.evergreenschool.domain.EmploymentType;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StaffType;
import jakarta.validation.constraints.AssertTrue;

import java.time.LocalDate;
import java.util.Set;

/**
 * The fields that creating and updating a user have in common.
 */
public interface UserProfileRequest {

    String firstName();

    String lastName();

    Gender gender();

    String mobile();

    String email();

    LocalDate dateOfBirth();

    String address();

    String employeeCode();

    String department();

    String designation();

    StaffType staffType();

    EmploymentType employmentType();

    LocalDate joiningDate();

    LocalDate relievingDate();

    Long reportingManagerId();

    EmploymentStatus employmentStatus();

    String emergencyContactName();

    String emergencyContactNumber();

    Set<Long> roleIds();

    @AssertTrue(message = "Gender must be MALE, FEMALE or OTHER.")
    default boolean isGenderSelected() {
        return gender() != Gender.NOT_SPECIFIED;
    }

    @AssertTrue(message = "Relieving date must be on or after the joining date.")
    default boolean isValidEmploymentPeriod() {
        return joiningDate() == null || relievingDate() == null
                || !relievingDate().isBefore(joiningDate());
    }
}
