package com.example.evergreenschool.dto;

import java.time.DayOfWeek;
import java.util.List;

public record TeacherTimetableResponse(

        TeacherResponse teacher,
        Long academicYearId,
        String yearName,

        // Empty until the Super Admin has set the school timings
        List<TimetablePeriodResponse> periods,

        // By day and time. A period that is not in the list is free.
        List<Slot> slots

) {

    public record Slot(
            Long id,
            DayOfWeek day,
            Long periodId,
            Long subjectId,
            String subjectName,
            Long classId,
            String className,
            String sectionName,
            String room) {
    }
}
