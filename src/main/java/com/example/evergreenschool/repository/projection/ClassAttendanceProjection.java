package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.StudentAttendanceStatus;

import java.time.LocalDate;

/**
 * The class on every row, with one row per student. A class without students has one row
 * with a null studentId.
 */
public interface ClassAttendanceProjection {

    Long getClassId();

    String getClassName();

    String getSectionName();

    Long getAcademicYearId();

    String getYearName();

    LocalDate getYearStart();

    LocalDate getYearEnd();

    // 1 if the school has purchased ATTENDANCE
    Integer getAttendanceEnabled();

    // 1 if the attendance of this day was already submitted
    Integer getSubmitted();

    String getWeeklyOffs();

    // Null if the day is not a holiday
    String getHolidayName();

    Long getStudentId();

    String getRollNumber();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    // Null if this student was not marked yet
    StudentAttendanceStatus getStatus();
}
