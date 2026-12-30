package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.EmploymentStatus;
import com.example.evergreenschool.domain.EmploymentType;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StaffType;
import com.example.evergreenschool.domain.UserStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "users",
        indexes = {
                // Lists the users of a school by ID without sorting
                @Index(
                        name = "idx_users_school_id",
                        columnList = "school_id, id"
                ),
                @Index(
                        name = "idx_users_school_status",
                        columnList = "school_id, status"
                ),
                @Index(
                        name = "idx_users_status",
                        columnList = "status"
                ),
                // Finds the team of a manager
                @Index(
                        name = "idx_users_reporting_manager",
                        columnList = "reporting_manager_id"
                )
        }
)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id")
    private Long schoolId;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(nullable = false, unique = true, length = 100)
    private String username;

    @Column(length = 150)
    private String email;

    @Column(length = 20)
    private String mobile;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    // Set by somebody else, so the user has to choose an own one first
    @Column(name = "must_change_password", nullable = false,
            columnDefinition = "tinyint(1) not null default 0")
    private boolean mustChangePassword;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false,
            columnDefinition = "varchar(20) not null default 'NOT_SPECIFIED'")
    private Gender gender;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(length = 500)
    private String address;

    @Column(name = "employee_code", length = 50)
    private String employeeCode;

    @Column(length = 100)
    private String department;

    @Column(length = 100)
    private String designation;

    @Enumerated(EnumType.STRING)
    @Column(name = "staff_type", columnDefinition = "varchar(20)")
    private StaffType staffType;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", columnDefinition = "varchar(30)")
    private EmploymentType employmentType;

    @Column(name = "joining_date")
    private LocalDate joiningDate;

    @Column(name = "relieving_date")
    private LocalDate relievingDate;

    // The supervisor. Null only for the IT admin and the Super Admin of a school.
    @Column(name = "reporting_manager_id")
    private Long reportingManagerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_status",
            columnDefinition = "varchar(30) default 'ACTIVE'")
    private EmploymentStatus employmentStatus;

    @Column(name = "emergency_contact_name", length = 150)
    private String emergencyContactName;

    @Column(name = "emergency_contact_number", length = 20)
    private String emergencyContactNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "last_login")
    private LocalDateTime lastLogin;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}