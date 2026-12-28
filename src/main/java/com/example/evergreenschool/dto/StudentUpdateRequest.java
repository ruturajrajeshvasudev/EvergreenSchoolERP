package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.BloodGroup;
import com.example.evergreenschool.domain.Gender;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * An optional field of the student that is left out becomes empty. Guardians and
 * academicMapping stay as they are if they are left out.
 */
public record StudentUpdateRequest(

        @NotBlank(message = "Admission number is required.")
        @Size(max = 50, message = "Admission number cannot exceed 50 characters.")
        String admissionNumber,

        @NotNull(message = "Admission date is required.")
        LocalDate admissionDate,

        @NotBlank(message = "First name is required.")
        @Size(max = 100, message = "First name cannot exceed 100 characters.")
        String firstName,

        @Size(max = 100, message = "Middle name cannot exceed 100 characters.")
        String middleName,

        @Size(max = 100, message = "Last name cannot exceed 100 characters.")
        String lastName,

        @NotNull(message = "Gender is required.")
        Gender gender,

        @NotNull(message = "Date of birth is required.")
        @Past(message = "Date of birth must be in the past.")
        LocalDate dateOfBirth,

        BloodGroup bloodGroup,

        @Pattern(regexp = "^\\s*$|^[+0-9\\-\\s()]{7,20}$",
                message = "Please enter a valid mobile number.")
        String mobile,

        @Email(message = "Please enter a valid email address.")
        @Size(max = 150, message = "Email cannot exceed 150 characters.")
        String email,

        @Size(max = 500, message = "Address cannot exceed 500 characters.")
        String address,

        @Size(max = 200, message = "Previous school name cannot exceed 200 characters.")
        String previousSchoolName,

        // The full list. An active guardian who is not in it becomes INACTIVE.
        @Size(min = 1, max = 5, message = "A student must have 1 to 5 guardians.")
        List<@NotNull(message = "Guardian details are required.") @Valid GuardianRequest> guardians,

        // Corrects the class of that academic year, or adds the student to a new one
        @Valid
        StudentAcademicMappingRequest academicMapping

) implements StudentDetailsRequest {

    @AssertTrue(message = "The same guardian is in the list twice.")
    public boolean isEachGuardianOnce() {

        if (guardians() == null) {
            return true;
        }

        List<Long> ids = guardians().stream()
                .filter(guardian -> guardian != null && guardian.id() != null)
                .map(GuardianRequest::id)
                .toList();

        return ids.stream().distinct().count() == ids.size();
    }

    // Never write personal details to the logs
    @Override
    public String toString() {
        return "StudentUpdateRequest[hidden]";
    }
}
