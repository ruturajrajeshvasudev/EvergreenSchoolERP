package com.example.evergreenschool.repository.projection;

/**
 * The class, with what a report card shows besides the marks.
 */
public interface ExamResultHeaderProjection extends ExamClassProjection {

    String getSchoolName();

    String getSchoolBoard();

    String getAddressLine1();

    String getAddressLine2();

    String getCity();

    String getState();

    String getPincode();

    String getContactNumber();

    // JSON list of grade and minPercentage, null if the school has set no grades
    String getGrades();
}
