package com.example.evergreenschool.dto;

import java.time.DayOfWeek;
import java.util.List;

public record ClassTimetableResponse(

        Long classId,
        String className,
        String sectionName,
        String room,
        Long academicYearId,
        String yearName,

        // Null: no class teacher yet
        TeacherResponse classTeacher,

        // The logged-in user may change this timetable
        boolean canEdit,

        // Empty until the Super Admin has set the school timings
        List<TimetablePeriodResponse> periods,

        // What can be selected for a lesson, also if it is not in the timetable yet
        List<Subject> subjects,

        // By day and time. A period that is not in the list is free.
        List<Slot> slots

) {

    public record Subject(
            Long id,
            String subjectName,
            String subjectCode,
            // Null: select a teacher before adding a lesson
            TeacherResponse teacher) {
    }

    public record Slot(
            Long id,
            DayOfWeek day,
            Long periodId,
            Long subjectId,
            String subjectName,
            TeacherResponse teacher,
            String room) {
    }
}
