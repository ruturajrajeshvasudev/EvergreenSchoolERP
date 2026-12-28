package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.BloodGroup;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.GuardianRelationship;
import com.example.evergreenschool.domain.StudentRecordStatus;
import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.repository.projection.GuardianProjection;
import com.example.evergreenschool.repository.projection.StudentDetailsProjection;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record StudentDetailsResponse(

        Long id,
        Long schoolId,
        String admissionNumber,
        LocalDate admissionDate,
        String firstName,
        String middleName,
        String lastName,
        Gender gender,
        LocalDate dateOfBirth,
        BloodGroup bloodGroup,
        String mobile,
        String email,
        String address,
        String previousSchoolName,
        StudentStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,

        // Active guardians, the primary contact first
        List<Guardian> guardians,

        // One per academic year, the newest first
        List<AcademicMapping> academicMappings

) {

    public record Guardian(

            Long id,
            String guardianName,
            GuardianRelationship relationship,
            String mobile,
            String email,
            String occupation,
            boolean isPrimaryContact

    ) {
    }

    public record AcademicMapping(

            Long academicYearId,
            String yearName,
            AcademicYearStatus yearStatus,
            Long classId,
            String className,
            String sectionName,
            String rollNumber,
            StudentRecordStatus status

    ) {
    }


    // Every row has the same student, and one academic year each

    public static StudentDetailsResponse from(
            List<StudentDetailsProjection> rows, List<GuardianProjection> guardians) {

        StudentDetailsProjection student = rows.get(0);

        return new StudentDetailsResponse(
                student.getId(),
                student.getSchoolId(),
                student.getAdmissionNumber(),
                student.getAdmissionDate(),
                student.getFirstName(),
                student.getMiddleName(),
                student.getLastName(),
                student.getGender(),
                student.getDateOfBirth(),
                student.getBloodGroup(),
                student.getMobile(),
                student.getEmail(),
                student.getAddress(),
                student.getPreviousSchoolName(),
                student.getStatus(),
                student.getCreatedAt(),
                student.getUpdatedAt(),
                guardians.stream().map(StudentDetailsResponse::toGuardian).toList(),
                rows.stream()
                        .filter(row -> row.getAcademicYearId() != null)
                        .map(StudentDetailsResponse::toMapping)
                        .toList()
        );
    }

    private static Guardian toGuardian(GuardianProjection guardian) {

        return new Guardian(
                guardian.getId(),
                guardian.getGuardianName(),
                guardian.getRelationship(),
                guardian.getMobile(),
                guardian.getEmail(),
                guardian.getOccupation(),
                guardian.getPrimaryContact()
        );
    }

    private static AcademicMapping toMapping(StudentDetailsProjection row) {

        return new AcademicMapping(
                row.getAcademicYearId(),
                row.getYearName(),
                row.getYearStatus(),
                row.getClassId(),
                row.getClassName(),
                row.getSectionName(),
                row.getRollNumber(),
                row.getMappingStatus()
        );
    }
}
