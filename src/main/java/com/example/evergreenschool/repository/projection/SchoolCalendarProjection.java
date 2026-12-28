package com.example.evergreenschool.repository.projection;

import java.time.LocalDate;

public interface SchoolCalendarProjection {

    String getWeeklyOffs();

    Integer getLeaveYearStartMonth();

    LocalDate getHolidayDate();

    String getHolidayName();
}
