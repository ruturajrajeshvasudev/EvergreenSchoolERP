package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamStatus;

import java.time.LocalDate;

/**
 * One row per exam and class of the logged-in teacher. An exam without such a class has one
 * row with a null classId, and a year without exams one row with a null examId.
 */
public interface ExamListProjection {

    Long getExamId();

    String getExamName();

    String getDescription();

    LocalDate getStartDate();

    LocalDate getEndDate();

    ExamStatus getExamStatus();

    Integer getTotalClasses();

    Integer getLockedClasses();

    Long getClassId();

    String getClassName();

    String getSectionName();

    ExamClassStatus getClassStatus();

    // 1 if the user is the class teacher, 0 if they teach a subject there
    Integer getClassTeacher();
}
