package com.example.evergreenschool.repository.projection;

import java.time.LocalDate;

public interface HolidayProjection {

    Long getId();

    LocalDate getHolidayDate();

    String getHolidayName();
}
