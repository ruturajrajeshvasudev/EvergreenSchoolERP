package com.example.evergreenschool.repository.projection;

/**
 * One row per subject of the exam. studentIds is a JSON list of the whole class.
 */
public interface ExamMissingProjection {

    String getSubjectName();

    Integer getStudents();

    Integer getMissing();

    String getStudentIds();
}
