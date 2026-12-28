package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.EmploymentStatus;
import com.example.evergreenschool.domain.EmploymentType;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StaffType;
import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.entity.User;
import com.example.evergreenschool.repository.projection.UserDetailsProjection;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record UserDetailsResponse(

        Long id,
        Long schoolId,
        String firstName,
        String lastName,
        String username,
        String email,
        String mobile,
        Gender gender,
        LocalDate dateOfBirth,
        String address,
        String employeeCode,
        String department,
        String designation,
        StaffType staffType,
        EmploymentType employmentType,
        LocalDate joiningDate,
        LocalDate relievingDate,
        Long reportingManagerId,
        EmploymentStatus employmentStatus,
        String emergencyContactName,
        String emergencyContactNumber,
        UserStatus status,
        LocalDateTime lastLogin,
        List<UserRoleResponse> roles,
        Long createdBy,
        LocalDateTime createdAt,
        Long modifiedBy,
        LocalDateTime updatedAt

) {

    public static UserDetailsResponse from(User user, List<UserRoleResponse> roles) {

        return new UserDetailsResponse(
                user.getId(),
                user.getSchoolId(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getMobile(),
                user.getGender(),
                user.getDateOfBirth(),
                user.getAddress(),
                user.getEmployeeCode(),
                user.getDepartment(),
                user.getDesignation(),
                user.getStaffType(),
                user.getEmploymentType(),
                user.getJoiningDate(),
                user.getRelievingDate(),
                user.getReportingManagerId(),
                user.getEmploymentStatus(),
                user.getEmergencyContactName(),
                user.getEmergencyContactNumber(),
                user.getStatus(),
                user.getLastLogin(),
                roles,
                user.getCreatedBy(),
                user.getCreatedAt(),
                user.getModifiedBy(),
                user.getUpdatedAt()
        );
    }

    public static UserDetailsResponse from(
            UserDetailsProjection user, List<UserRoleResponse> roles) {

        return new UserDetailsResponse(
                user.getId(),
                user.getSchoolId(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getMobile(),
                user.getGender(),
                user.getDateOfBirth(),
                user.getAddress(),
                user.getEmployeeCode(),
                user.getDepartment(),
                user.getDesignation(),
                user.getStaffType(),
                user.getEmploymentType(),
                user.getJoiningDate(),
                user.getRelievingDate(),
                user.getReportingManagerId(),
                user.getEmploymentStatus(),
                user.getEmergencyContactName(),
                user.getEmergencyContactNumber(),
                user.getStatus(),
                user.getLastLogin(),
                roles,
                user.getCreatedBy(),
                user.getCreatedAt(),
                user.getModifiedBy(),
                user.getUpdatedAt()
        );
    }
}
