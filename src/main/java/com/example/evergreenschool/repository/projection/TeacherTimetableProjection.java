package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.UserStatus;

import java.time.DayOfWeek;

/**
 * One lesson of a teacher. The slot is null for somebody without lessons.
 */
public interface TeacherTimetableProjection {

    Long getTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();

    Long getSlotId();

    DayOfWeek getDayOfWeek();

    Long getPeriodId();

    Long getSubjectId();

    String getSubjectName();

    Long getClassId();

    String getClassName();

    String getSectionName();

    String getRoom();
}
