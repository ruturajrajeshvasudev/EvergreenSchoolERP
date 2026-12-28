package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.UserStatus;

import java.math.BigDecimal;

/**
 * One subject of a class. examSubjectId is null while the subject is not part of the exam.
 */
public interface ExamSubjectProjection {

    Long getSubjectId();

    String getSubjectName();

    String getSubjectCode();

    Long getTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();

    Long getExamSubjectId();

    BigDecimal getTheoryMaxMarks();

    BigDecimal getTheoryPassingMarks();

    BigDecimal getPracticalMaxMarks();

    BigDecimal getPracticalPassingMarks();

    Integer getStudents();

    // Students with complete marks
    Integer getEntered();
}
