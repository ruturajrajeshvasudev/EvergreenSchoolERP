package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.ClassTimetableResponse;
import com.example.evergreenschool.dto.TeacherTimetableResponse;
import com.example.evergreenschool.dto.TimetableSlotRequest;

import java.util.List;

/**
 * editsEveryClass is true for the Super Admin. Everybody else changes only the classes
 * they are the class teacher of.
 */
public interface TimetableService {

    ClassTimetableResponse getClassTimetable(
            Long schoolId, Long classId, Long userId, boolean editsEveryClass);

    TeacherTimetableResponse getTeacherTimetable(Long schoolId, Long teacherId, Long yearId);

    void addSlots(
            Long schoolId, Long classId, Long userId, boolean editsEveryClass,
            List<TimetableSlotRequest> slots);

    void updateSlot(
            Long schoolId, Long classId, Long slotId, Long userId, boolean editsEveryClass,
            TimetableSlotRequest request);

    void deleteSlot(
            Long schoolId, Long classId, Long slotId, Long userId, boolean editsEveryClass);
}
