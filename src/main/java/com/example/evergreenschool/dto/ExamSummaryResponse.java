package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamStatus;

import java.time.LocalDate;
import java.util.List;

public record ExamSummaryResponse(

        Long id,
        String examName,
        String description,
        LocalDate startDate,
        LocalDate endDate,
        ExamStatus status,
        int totalClasses,
        int lockedClasses,

        // The classes in which the logged-in user enters marks
        List<MyClass> myClasses

) {

    public record MyClass(

            Long classId,
            String className,
            String sectionName,
            ExamClassStatus status,

            // True: the class teacher, for every subject. False: only their own subjects.
            boolean classTeacher
    ) {
    }
}
