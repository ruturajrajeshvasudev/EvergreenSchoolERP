package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.EmploymentStatus;
import com.example.evergreenschool.domain.EmploymentType;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StaffType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.Set;

public record UserRegistrationRequest(

        // The IT admin must select a school. Others can leave it out.
        Long schoolId,

        @NotBlank(message = "First name is required.")
        @Size(max = 100)
        String firstName,

        @NotBlank(message = "Last name is required.")
        @Size(max = 100)
        String lastName,

        @NotBlank(message = "Username is required.")
        @Size(max = 100)
        String username,

        @NotBlank(message = "Password is required.")
        @Size(min = 12, max = 72,
                message = "Password must be between 12 and 72 characters.")
        String password,

        @NotNull(message = "Gender is required.")
        Gender gender,

        @NotBlank(message = "Mobile number is required.")
        @Pattern(regexp = "^\\s*$|^[+0-9\\-\\s()]{7,20}$",
                message = "Please enter a valid mobile number.")
        String mobile,

        @Email(message = "Please enter a valid email address.")
        @Size(max = 150)
        String email,

        @Past(message = "Date of birth must be in the past.")
        LocalDate dateOfBirth,

        @Size(max = 500)
        String address,

        @Size(max = 50)
        String employeeCode,

        @Size(max = 100)
        String department,

        @Size(max = 100)
        String designation,

        StaffType staffType,

        EmploymentType employmentType,

        LocalDate joiningDate,

        LocalDate relievingDate,

        // The supervisor. Left out: the Super Admin of the school.
        @Positive(message = "Invalid reporting manager ID.")
        Long reportingManagerId,

        EmploymentStatus employmentStatus,

        @Size(max = 150)
        String emergencyContactName,

        @Pattern(regexp = "^\\s*$|^[+0-9\\-\\s()]{7,20}$",
                message = "Please enter a valid emergency contact number.")
        String emergencyContactNumber,


        @Size(max = 50, message = "A user can have at most 50 roles.")
        Set<@NotNull(message = "Role ID is required.")
        @Positive(message = "Invalid role ID.")
                Long> roleIds

) implements UserProfileRequest {

    // Never write the password or personal details to the logs
    @Override
    public String toString() {
        return "UserRegistrationRequest[hidden]";
    }
}
