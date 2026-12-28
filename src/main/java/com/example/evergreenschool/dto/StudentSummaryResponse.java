package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.repository.projection.StudentSummaryProjection;

import java.time.LocalDate;

/**
 * One line of the student list. The class and section are those of the selected
 * academic year, and null if the student is not in it. The guardian is the primary contact.
 */
public record StudentSummaryResponse(

        Long id,
        String admissionNumber,
        LocalDate admissionDate,
        String firstName,
        String middleName,
        String lastName,
        Gender gender,
        StudentStatus status,
        Long academicYearId,
        Long classId,
        String className,
        String sectionName,
        String rollNumber,
        String guardianName,
        String guardianMobile

) {

    public static StudentSummaryResponse from(StudentSummaryProjection student) {

        return new StudentSummaryResponse(
                student.getId(),
                student.getAdmissionNumber(),
                student.getAdmissionDate(),
                student.getFirstName(),
                student.getMiddleName(),
                student.getLastName(),
                student.getGender(),
                student.getStatus(),
                student.getAcademicYearId(),
                student.getClassId(),
                student.getClassName(),
                student.getSectionName(),
                student.getRollNumber(),
                student.getGuardianName(),
                student.getGuardianMobile()
        );
    }
}
