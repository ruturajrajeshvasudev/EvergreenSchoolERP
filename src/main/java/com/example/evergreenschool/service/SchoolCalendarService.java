package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.CalendarItemResponse;
import com.example.evergreenschool.dto.CreateSchoolEventResponse;
import com.example.evergreenschool.dto.SchoolEventRequest;

import java.time.LocalDate;
import java.util.List;

public interface SchoolCalendarService {

    List<CalendarItemResponse> getCalendar(Long schoolId, LocalDate from, LocalDate to);

    List<CalendarItemResponse> getUpcoming(Long schoolId, int limit);

    CreateSchoolEventResponse createEvent(Long schoolId, Long userId, SchoolEventRequest request);

    void updateEvent(Long schoolId, Long userId, Long eventId, SchoolEventRequest request);

    void deleteEvent(Long schoolId, Long userId, Long eventId);
}
