package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.SchoolStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(
        name = "schools",
        indexes = {
                @Index(
                        name = "idx_schools_status_deleted",
                        columnList = "status, deleted_at"
                ),
                @Index(
                        name = "idx_schools_city_state",
                        columnList = "city, state"
                )
        }
)
@SQLDelete(
        sql = "UPDATE schools SET deleted_at = CURRENT_TIMESTAMP(6), status = 'INACTIVE' WHERE id = ?"
)
@SQLRestriction("deleted_at IS NULL")
@Getter
@Setter
@NoArgsConstructor
public class School {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // An optional code. Never use it to find or link a school: use id.
    @Column(name = "school_id", nullable = true, unique = true, length = 32)
    private String schoolId;

    @Column(name = "school_name", nullable = false, length = 200)
    private String schoolName;

    @Column(name = "address_line1", nullable = false, length = 255)
    private String addressLine1;

    @Column(name = "address_line2", length = 255)
    private String addressLine2;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @Column(name = "state", nullable = false, length = 100)
    private String state;

    @Column(name = "country", nullable = false, length = 100)
    private String country;

    @Column(name = "pincode", nullable = false, length = 20)
    private String pincode;

    @Column(name = "contact_person", nullable = false, length = 150)
    private String contactPerson;

    @Column(name = "contact_number", nullable = false, length = 25)
    private String contactNumber;

    @Column(name = "email", nullable = false, unique = true, length = 150)
    private String email;

    @Column(name = "website", length = 255)
    private String website;

    @Column(name = "board", nullable = false, length = 50)
    private String board;

    @Column(name = "school_package", nullable = false, length = 50)
    private String schoolPackage;

    @Column(name = "activation_start_date", nullable = false)
    private LocalDate activationStartDate;

    @Column(name = "activation_end_date", nullable = false)
    private LocalDate activationEndDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SchoolStatus status = SchoolStatus.ACTIVE;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
