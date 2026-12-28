package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.Gender;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One row per student and subject of a locked class.
 */
public interface ExamResultProjection {

    Long getStudentId();

    String getAdmissionNumber();

    String getRollNumber();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    Gender getGender();

    LocalDate getDateOfBirth();

    String getGuardianName();

    Long getSubjectId();

    String getSubjectName();

    String getSubjectCode();

    BigDecimal getTheoryMaxMarks();

    BigDecimal getTheoryPassingMarks();

    BigDecimal getPracticalMaxMarks();

    BigDecimal getPracticalPassingMarks();

    BigDecimal getTheoryMarks();

    // The three flags are null if nothing was entered for this student
    Boolean getTheoryAbsent();

    BigDecimal getPracticalMarks();

    Boolean getPracticalAbsent();

    Boolean getNotApplicable();
}
