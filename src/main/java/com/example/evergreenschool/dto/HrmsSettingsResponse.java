package com.example.evergreenschool.dto;

import java.time.DayOfWeek;
import java.util.Set;

public record HrmsSettingsResponse(

        Set<DayOfWeek> weeklyOffs,
        int leaveYearStartMonth

) {
}
