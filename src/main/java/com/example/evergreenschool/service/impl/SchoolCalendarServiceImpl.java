package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.CalendarItemResponse;
import com.example.evergreenschool.dto.CreateSchoolEventResponse;
import com.example.evergreenschool.dto.SchoolEventRequest;
import com.example.evergreenschool.entity.SchoolEvent;
import com.example.evergreenschool.exception.DatabaseErrors;
import com.example.evergreenschool.repository.SchoolEventRepository;
import com.example.evergreenschool.service.SchoolCalendarService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolCalendarServiceImpl implements SchoolCalendarService {

    private static final int MAX_PERIOD_DAYS = 366;

    private static final String DUPLICATE_EVENT =
            "This school already has an event with this heading on this start date.";

    private final SchoolEventRepository eventRepository;


    // HOLIDAYS AND EVENTS TOGETHER

    // Without dates it is this month. With one date, the month of that date.

    @Override
    public List<CalendarItemResponse> getCalendar(Long schoolId, LocalDate from, LocalDate to) {

        LocalDate known = from != null ? from : to != null ? to : SchoolCalendar.today();
        LocalDate first = from != null ? from : YearMonth.from(known).atDay(1);
        LocalDate last = to != null ? to : YearMonth.from(known).atEndOfMonth();

        if (last.isBefore(first) || last.isAfter(first.plusDays(MAX_PERIOD_DAYS))) {
            throw HrmsErrors.badRequest(
                    "The end date must be on or after the start date, at most one year later.");
        }

        return find(schoolId, first, last, Integer.MAX_VALUE);
    }

    // What runs today comes first, then everything of the next year by date

    @Override
    public List<CalendarItemResponse> getUpcoming(Long schoolId, int limit) {

        LocalDate today = SchoolCalendar.today();

        return find(schoolId, today, today.plusYears(1), limit);
    }

    private List<CalendarItemResponse> find(
            Long schoolId, LocalDate from, LocalDate to, int limit) {

        return eventRepository.findCalendar(
                        schoolId, from, to,
                        from.minusDays(SchoolEventRequest.MAX_DAYS_AFTER_START),
                        limit)
                .stream()
                .map(item -> new CalendarItemResponse(
                        item.getType(),
                        item.getEventId(),
                        item.getHeading(),
                        item.getDescription(),
                        item.getStartDate(),
                        item.getEndDate()))
                .toList();
    }


    // EVENTS

    @Override
    public CreateSchoolEventResponse createEvent(
            Long schoolId, Long userId, SchoolEventRequest request) {

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        SchoolEvent event = new SchoolEvent();
        event.setSchoolId(schoolId);
        event.setHeading(HrmsErrors.clean(request.heading()));
        event.setDescription(description(request));
        event.setStartDate(request.startDate());
        event.setEndDate(request.lastDate());
        event.setCreatedBy(userId);
        event.setCreatedAt(now);
        event.setModifiedBy(userId);
        event.setUpdatedAt(now);

        try {
            eventRepository.save(event);
        } catch (DataIntegrityViolationException exception) {
            throw duplicateEvent(exception);
        }

        log.info("Event created. eventId={}, schoolId={}, by={}",
                event.getId(), schoolId, userId);

        return new CreateSchoolEventResponse(event.getId(), "Event created successfully.");
    }

    @Override
    @Transactional
    public void updateEvent(
            Long schoolId, Long userId, Long eventId, SchoolEventRequest request) {

        try {

            int updated = eventRepository.updateEvent(
                    schoolId,
                    eventId,
                    HrmsErrors.clean(request.heading()),
                    description(request),
                    request.startDate(),
                    request.lastDate(),
                    userId);

            if (updated == 0) {
                throw eventNotFound();
            }

        } catch (DataIntegrityViolationException exception) {
            throw duplicateEvent(exception);
        }

        log.info("Event updated. eventId={}, schoolId={}, by={}", eventId, schoolId, userId);
    }

    @Override
    @Transactional
    public void deleteEvent(Long schoolId, Long userId, Long eventId) {

        if (eventRepository.deleteEvent(schoolId, eventId) == 0) {
            throw eventNotFound();
        }

        log.info("Event deleted. eventId={}, schoolId={}, by={}", eventId, schoolId, userId);
    }


    // HELPERS

    private static String description(SchoolEventRequest request) {
        return request.description() == null || request.description().isBlank()
                ? null : request.description().strip();
    }

    private static RuntimeException eventNotFound() {
        return HrmsErrors.notFound("The event was not found.");
    }

    // Any other database error is left to GlobalExceptionHandler

    private static RuntimeException duplicateEvent(DataIntegrityViolationException exception) {
        return DatabaseErrors.isDuplicateEntry(exception)
                ? HrmsErrors.conflict(DUPLICATE_EVENT) : exception;
    }
}
