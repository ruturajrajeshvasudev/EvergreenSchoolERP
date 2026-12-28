package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.StudentAttendanceStatus;

import java.time.LocalDate;
import java.util.List;

/**
 * The class once, and its students of one day. On a weekly off or a holiday, dayOff has
 * its name and nobody can be marked.
 */
public record ClassStudentsResponse(

        ClassTeacherOfResponse classDetails,
        LocalDate date,
        String dayOff,
        boolean attendanceSubmitted,
        List<Student> students

) {

    // The status is null as long as the student was not marked on this day
    public record Student(

            Long studentId,
            String rollNumber,
            String studentName,
            StudentAttendanceStatus status

    ) {
    }
}
