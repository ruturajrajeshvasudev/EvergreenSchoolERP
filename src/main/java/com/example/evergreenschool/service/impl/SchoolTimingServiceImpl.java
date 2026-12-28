package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.PeriodType;
import com.example.evergreenschool.dto.SchoolTimingRequest;
import com.example.evergreenschool.dto.SchoolTimingResponse;
import com.example.evergreenschool.dto.TimetablePeriodResponse;
import com.example.evergreenschool.repository.TimetablePeriodRepository;
import com.example.evergreenschool.repository.TimetableSlotRepository;
import com.example.evergreenschool.repository.projection.TimetablePeriodProjection;
import com.example.evergreenschool.service.SchoolTimingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolTimingServiceImpl implements SchoolTimingService {

    private final TimetablePeriodRepository periodRepository;
    private final TimetableSlotRepository slotRepository;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // GET

    @Override
    public SchoolTimingResponse getTiming(Long schoolId, Long yearId) {

        List<TimetablePeriodProjection> rows = periodRepository.findTiming(schoolId, yearId);

        if (rows.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        if (!isSet(rows)) {
            throw notSet();
        }

        TimetablePeriodProjection year = rows.get(0);
        List<TimetablePeriodResponse> periods = toPeriods(rows);

        return new SchoolTimingResponse(
                year.getAcademicYearId(),
                year.getYearName(),
                year.getSchoolStartTime(),
                year.getSchoolEndTime(),
                (int) periods.stream()
                        .filter(period -> period.type() == PeriodType.PERIOD)
                        .count(),
                periods);
    }

    static List<TimetablePeriodResponse> toPeriods(List<TimetablePeriodProjection> rows) {

        return rows.stream()
                .filter(row -> row.getPeriodId() != null)
                .map(row -> new TimetablePeriodResponse(
                        row.getPeriodId(),
                        row.getPeriodType(),
                        row.getPeriodName(),
                        row.getStartTime(),
                        row.getEndTime()))
                .toList();
    }


    // CREATE

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void createTiming(
            Long schoolId, Long yearId, Long userId, SchoolTimingRequest request) {

        List<SchoolTimingRequest.Period> periods = checkedPeriods(request);
        List<TimetablePeriodProjection> rows = lockOpenYear(schoolId, yearId);

        if (isSet(rows)) {
            throw errors.conflict("The school timings are already set. Please update them.");
        }

        requireKnownIds(periods, Map.of());

        save(schoolId, rows.get(0).getAcademicYearId(), userId, request, periods);
    }


    // UPDATE: the request is the whole day. A period that is left out is removed.

    // Lessons stay with their period when its name or time changes. Lessons of a period
    // that is removed, or that becomes a break, are only removed after a confirmation.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateTiming(
            Long schoolId, Long yearId, Long userId,
            SchoolTimingRequest request, boolean removeLessons) {

        List<SchoolTimingRequest.Period> periods = checkedPeriods(request);
        List<TimetablePeriodProjection> rows = lockOpenYear(schoolId, yearId);

        if (!isSet(rows)) {
            throw notSet();
        }

        Map<Long, TimetablePeriodProjection> saved = rows.stream()
                .collect(Collectors.toMap(TimetablePeriodProjection::getPeriodId, row -> row));

        requireKnownIds(periods, saved);

        Set<Long> removed = new HashSet<>(saved.keySet());
        Set<Long> withoutLessons = new HashSet<>(saved.keySet());

        for (SchoolTimingRequest.Period period : periods) {

            removed.remove(period.id());

            if (period.type() == PeriodType.PERIOD) {
                withoutLessons.remove(period.id());
            }
        }

        if (!withoutLessons.isEmpty()) {
            removeLessons(withoutLessons, saved, removeLessons);
        }

        if (!removed.isEmpty()) {
            periodRepository.deletePeriods(removed);
        }

        save(schoolId, rows.get(0).getAcademicYearId(), userId, request, periods);
    }

    private void removeLessons(
            Set<Long> periodIds, Map<Long, TimetablePeriodProjection> saved, boolean confirmed) {

        if (confirmed) {
            slotRepository.deleteInPeriods(periodIds);
            return;
        }

        int lessons = slotRepository.countInPeriods(periodIds);

        if (lessons > 0) {
            throw errors.conflict("The timetables of the classes have " + lessons
                    + (lessons == 1 ? " lesson" : " lessons") + " in " + periodIds.stream()
                    .map(saved::get)
                    .filter(period -> period.getPeriodType() == PeriodType.PERIOD)
                    .sorted(Comparator.comparing(TimetablePeriodProjection::getStartTime))
                    .map(TimetablePeriodProjection::getPeriodName)
                    .collect(Collectors.joining(", "))
                    + ". Please confirm that they are removed.");
        }
    }

    private void save(
            Long schoolId, Long yearId, Long userId,
            SchoolTimingRequest request, List<SchoolTimingRequest.Period> periods) {

        periodRepository.saveSchoolTime(yearId, request.startTime(), request.endTime(), userId);
        periodRepository.savePeriods(
                schoolId, yearId, jsonMapper.writeValueAsString(periods), userId);

        log.info("School timings saved. schoolId={}, yearId={}, periodsAndBreaks={}, by={}",
                schoolId, yearId, periods.size(), userId);
    }


    // CHECKS

    // In the order of the day, with clean names. Time between two periods may stay free.

    private static List<SchoolTimingRequest.Period> checkedPeriods(SchoolTimingRequest request) {

        if (!request.startTime().isBefore(request.endTime())) {
            throw HrmsErrors.badRequest("The school must end after it starts.");
        }

        List<SchoolTimingRequest.Period> periods = request.periods().stream()
                .map(period -> new SchoolTimingRequest.Period(
                        period.id(),
                        period.type(),
                        AcademicErrors.clean(period.name()),
                        period.startTime(),
                        period.endTime()))
                .sorted(Comparator.comparing(SchoolTimingRequest.Period::startTime))
                .toList();

        Set<String> names = new HashSet<>();
        Set<Long> ids = new HashSet<>();
        SchoolTimingRequest.Period before = null;

        for (SchoolTimingRequest.Period period : periods) {

            if (!period.startTime().isBefore(period.endTime())) {
                throw HrmsErrors.badRequest(period.name() + " must end after it starts.");
            }

            if (period.startTime().isBefore(request.startTime())
                    || period.endTime().isAfter(request.endTime())) {
                throw HrmsErrors.badRequest(period.name() + " is outside the school time "
                        + request.startTime() + " to " + request.endTime() + ".");
            }

            if (before != null && period.startTime().isBefore(before.endTime())) {
                throw HrmsErrors.badRequest(
                        before.name() + " and " + period.name() + " overlap.");
            }

            if (!names.add(period.name().toLowerCase(Locale.ROOT))) {
                throw HrmsErrors.badRequest("The name " + period.name() + " is used twice.");
            }

            if (period.id() != null && !ids.add(period.id())) {
                throw HrmsErrors.badRequest("A period ID is used twice.");
            }

            before = period;
        }

        if (periods.stream().noneMatch(period -> period.type() == PeriodType.PERIOD)) {
            throw HrmsErrors.badRequest("Please add at least one period.");
        }

        return periods;
    }

    private static void requireKnownIds(
            List<SchoolTimingRequest.Period> periods, Map<Long, ?> saved) {

        for (SchoolTimingRequest.Period period : periods) {
            if (period.id() != null && !saved.containsKey(period.id())) {
                throw HrmsErrors.badRequest(
                        period.name() + " has a period ID that is not in these school timings.");
            }
        }
    }

    private List<TimetablePeriodProjection> lockOpenYear(Long schoolId, Long yearId) {

        List<TimetablePeriodProjection> rows =
                periodRepository.findTimingForUpdate(schoolId, yearId);

        if (rows.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        if (AcademicErrors.isArchived(rows.get(0).getYearStatus())) {
            throw errors.archived();
        }

        return rows;
    }

    private static boolean isSet(List<TimetablePeriodProjection> rows) {
        return rows.get(0).getPeriodId() != null;
    }

    private RuntimeException notSet() {
        return errors.notFound("The school timings are not set yet.");
    }
}
