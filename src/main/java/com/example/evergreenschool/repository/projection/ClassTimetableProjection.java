package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.UserStatus;

import java.time.DayOfWeek;

/**
 * One lesson of a class. The slot is null for a subject without lessons, and the subject for a
 * class without subjects.
 */
public interface ClassTimetableProjection {

    Long getClassId();

    String getClassName();

    String getSectionName();

    String getClassRoom();

    Long getAcademicYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    Long getClassTeacherId();

    String getClassTeacherCode();

    String getClassTeacherFirstName();

    String getClassTeacherLastName();

    UserStatus getClassTeacherStatus();

    Long getSubjectId();

    String getSubjectName();

    String getSubjectCode();

    Long getTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();

    Long getSlotId();

    DayOfWeek getDayOfWeek();

    Long getPeriodId();

    String getSlotRoom();
}
