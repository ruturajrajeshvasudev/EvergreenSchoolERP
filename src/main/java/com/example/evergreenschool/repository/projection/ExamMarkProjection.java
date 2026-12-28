package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.UserStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The subject on every row, with one row per student of the class. A class without students
 * has one row with a null studentId.
 */
public interface ExamMarkProjection {

    Long getSubjectId();

    String getSubjectName();

    String getSubjectCode();

    Long getTeacherId();

    String getEmployeeCode();

    String getTeacherFirstName();

    String getTeacherLastName();

    UserStatus getTeacherStatus();

    Long getExamSubjectId();

    Long getStudentId();

    String getRollNumber();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    String getSavedByFirstName();

    String getSavedByLastName();

    LocalDateTime getSavedAt();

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
