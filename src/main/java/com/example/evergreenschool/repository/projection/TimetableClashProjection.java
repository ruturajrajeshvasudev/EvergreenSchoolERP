package com.example.evergreenschool.repository.projection;

import java.time.DayOfWeek;

/**
 * A lesson of another class at the same time, with the same teacher or in the same room.
 */
public interface TimetableClashProjection {

    DayOfWeek getDayOfWeek();

    String getPeriodName();

    String getClassName();

    String getSectionName();

    Integer getSameTeacher();

    String getFirstName();

    String getLastName();

    String getRoom();
}
