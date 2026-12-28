package com.example.evergreenschool.repository.projection;

import java.math.BigDecimal;

/**
 * What is already saved for one subject, to check a change of the maximum marks.
 */
public interface ExamSubjectMarksProjection {

    Long getSubjectId();

    String getSubjectName();

    // 1 if the subject is part of the exam
    Integer getInExam();

    Integer getSavedMarks();

    // How many students have something in this part, marks or absent
    Integer getTheoryEntries();

    Integer getPracticalEntries();

    BigDecimal getHighestTheory();

    BigDecimal getHighestPractical();
}
