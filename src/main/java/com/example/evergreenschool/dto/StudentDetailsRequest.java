package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.BloodGroup;
import com.example.evergreenschool.domain.Gender;
import jakarta.validation.constraints.AssertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * The fields that registering and updating a student have in common.
 */
public interface StudentDetailsRequest {

    String admissionNumber();

    LocalDate admissionDate();

    String firstName();

    String middleName();

    String lastName();

    Gender gender();

    LocalDate dateOfBirth();

    BloodGroup bloodGroup();

    String mobile();

    String email();

    String address();

    String previousSchoolName();

    List<GuardianRequest> guardians();

    @AssertTrue(message = "Gender must be MALE, FEMALE or OTHER.")
    default boolean isGenderSelected() {
        return gender() != Gender.NOT_SPECIFIED;
    }

    @AssertTrue(message = "Admission date must be after the date of birth.")
    default boolean isValidAdmissionDate() {
        return admissionDate() == null || dateOfBirth() == null
                || admissionDate().isAfter(dateOfBirth());
    }

    @AssertTrue(message = "Exactly one guardian must be the primary contact.")
    default boolean isOnePrimaryContact() {
        return guardians() == null || guardians().isEmpty()
                || guardians().stream()
                .filter(Objects::nonNull)
                .filter(GuardianRequest::isPrimaryContact)
                .count() == 1;
    }
}
