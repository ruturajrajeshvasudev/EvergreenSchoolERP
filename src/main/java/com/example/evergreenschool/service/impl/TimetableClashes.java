package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.repository.TimetablePeriodRepository;
import com.example.evergreenschool.repository.TimetableSlotRepository;
import com.example.evergreenschool.repository.projection.LockedPeriodProjection;
import com.example.evergreenschool.repository.projection.TimetableClashProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Nobody teaches two classes at once, and no room has two classes at once. Used by
 * everything that can break this. Call a lock method first and refuseClashes after the
 * change, in one READ_COMMITTED transaction: the exception undoes the change.
 */
@Component
@RequiredArgsConstructor
class TimetableClashes {

    private final TimetablePeriodRepository periodRepository;
    private final TimetableSlotRepository slotRepository;


    List<LockedPeriodProjection> lockPeriods(Long schoolId, Long classId) {
        return periodRepository.lockPeriodsOfClass(schoolId, classId);
    }

    // The class of the subject. Empty if there cannot be any lessons yet.

    Optional<Long> lockClassOfSubject(Long schoolId, Long subjectId) {

        return periodRepository.lockPeriodsOfSubject(schoolId, subjectId).stream()
                .findFirst()
                .map(LockedPeriodProjection::getClassId);
    }

    void refuseClashes(Long classId) {

        List<TimetableClashProjection> clashes = slotRepository.findClashes(classId);

        if (!clashes.isEmpty()) {
            throw HrmsErrors.conflict("The timetable has a clash. " + clashes.stream()
                    .map(TimetableClashes::describe)
                    .collect(Collectors.joining(" ")));
        }
    }

    private static String describe(TimetableClashProjection clash) {

        String otherClass = className(clash.getClassName(), clash.getSectionName());

        return dayName(clash.getDayOfWeek()) + ", " + clash.getPeriodName() + ": "
                + (clash.getSameTeacher() != 0
                ? clash.getFirstName() + " " + clash.getLastName()
                + " already teaches " + otherClass + "."
                : clash.getRoom() + " is already used by " + otherClass + ".");
    }

    static String className(String className, String sectionName) {
        return sectionName == null ? className : className + " " + sectionName;
    }

    static String dayName(DayOfWeek day) {
        return day.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }
}
