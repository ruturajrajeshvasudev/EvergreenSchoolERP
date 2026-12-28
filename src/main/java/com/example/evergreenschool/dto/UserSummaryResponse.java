package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.EmploymentStatus;
import com.example.evergreenschool.domain.EmploymentType;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StaffType;
import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.repository.projection.UserSummaryProjection;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * One line of the user list. Address, date of birth and emergency contact are
 * only in the details of a single user.
 */
public record UserSummaryResponse(

        Long id,
        Long schoolId,
        String employeeCode,
        String firstName,
        String lastName,
        String username,
        String email,
        String mobile,
        Gender gender,
        String department,
        String designation,
        StaffType staffType,
        EmploymentType employmentType,
        EmploymentStatus employmentStatus,
        LocalDate joiningDate,
        Long reportingManagerId,
        UserStatus status,
        LocalDateTime lastLogin,
        List<UserRoleResponse> roles

) {

    public static UserSummaryResponse from(
            UserSummaryProjection user, List<UserRoleResponse> roles) {

        return new UserSummaryResponse(
                user.getId(),
                user.getSchoolId(),
                user.getEmployeeCode(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getMobile(),
                user.getGender(),
                user.getDepartment(),
                user.getDesignation(),
                user.getStaffType(),
                user.getEmploymentType(),
                user.getEmploymentStatus(),
                user.getJoiningDate(),
                user.getReportingManagerId(),
                user.getStatus(),
                user.getLastLogin(),
                roles
        );
    }
}
