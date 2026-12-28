package com.example.evergreenschool.dto;

import java.time.LocalDate;

public record HolidayResponse(

        Long id,
        LocalDate date,
        String holidayName

) {
}
