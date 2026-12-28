package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.exception.DatabaseErrors;
import com.example.evergreenschool.repository.HolidayRepository;
import com.example.evergreenschool.repository.HrmsSettingsRepository;
import com.example.evergreenschool.repository.LeaveTypeRepository;
import com.example.evergreenschool.repository.SchoolRepository;
import com.example.evergreenschool.repository.projection.HrmsSettingsProjection;
import com.example.evergreenschool.service.HrmsSetupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class HrmsSetupServiceImpl implements HrmsSetupService {

    private static final String DUPLICATE_TYPE =
            "This school already has a leave type with this name. It may be inactive.";

    private final HrmsSettingsRepository settingsRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final HolidayRepository holidayRepository;
    private final SchoolRepository schoolRepository;


    // SETTINGS

    @Override
    public HrmsSettingsResponse getSettings(Long schoolId) {

        HrmsSettingsProjection settings = settingsRepository.findSettings(schoolId)
                .orElseThrow(HrmsErrors::schoolNotFound);

        return new HrmsSettingsResponse(
                SchoolCalendar.parseDays(settings.getWeeklyOffs()),
                settings.getLeaveYearStartMonth());
    }

    @Override
    @Transactional
    public void saveSettings(Long schoolId, Long userId, HrmsSettingsRequest request) {

        String weeklyOffs = request.weeklyOffs().stream()
                .sorted()
                .map(DayOfWeek::name)
                .collect(Collectors.joining(","));

        if (settingsRepository.saveSettings(
                schoolId, weeklyOffs, request.leaveYearStartMonth(), userId) == 0) {
            throw HrmsErrors.schoolNotFound();
        }

        log.info("HRMS settings saved. schoolId={}, by={}", schoolId, userId);
    }


    // LEAVE TYPES

    @Override
    public List<LeaveTypeResponse> getLeaveTypes(Long schoolId) {

        return leaveTypeRepository.findBySchool(schoolId).stream()
                .map(type -> new LeaveTypeResponse(
                        type.getId(),
                        type.getTypeName(),
                        type.getDaysPerYear(),
                        type.getNeedsHrApproval(),
                        type.getLongLeave(),
                        type.getPaid(),
                        type.getStatus()
                ))
                .toList();
    }

    @Override
    @Transactional
    public void createLeaveType(Long schoolId, Long userId, CreateLeaveTypeRequest request) {

        try {

            int created = leaveTypeRepository.createLeaveType(
                    schoolId,
                    HrmsErrors.clean(request.typeName()),
                    request.daysPerYear(),
                    request.needsHrApproval(),
                    request.longLeave(),
                    request.paid(),
                    userId
            );

            if (created == 0) {
                throw HrmsErrors.schoolNotFound();
            }

        } catch (DataIntegrityViolationException exception) {
            throw duplicateType(exception);
        }

        log.info("Leave type created. schoolId={}, by={}", schoolId, userId);
    }

    @Override
    @Transactional
    public void updateLeaveType(
            Long schoolId, Long userId, Long typeId, UpdateLeaveTypeRequest request) {

        try {

            int updated = leaveTypeRepository.updateLeaveType(
                    schoolId,
                    typeId,
                    HrmsErrors.clean(request.typeName()),
                    request.daysPerYear(),
                    request.needsHrApproval(),
                    request.longLeave(),
                    request.paid(),
                    request.status().name(),
                    userId
            );

            if (updated == 0) {
                throw HrmsErrors.notFound("The leave type was not found.");
            }

        } catch (DataIntegrityViolationException exception) {
            throw duplicateType(exception);
        }

        log.info("Leave type updated. typeId={}, status={}, by={}",
                typeId, request.status(), userId);
    }

    // Any other database error is left to GlobalExceptionHandler

    private RuntimeException duplicateType(DataIntegrityViolationException exception) {
        return DatabaseErrors.isDuplicateEntry(exception)
                ? HrmsErrors.conflict(DUPLICATE_TYPE) : exception;
    }


    // HOLIDAYS

    @Override
    public List<HolidayResponse> getHolidays(Long schoolId, LocalDate from, LocalDate to) {

        int year = SchoolCalendar.today().getYear();
        LocalDate first = from != null ? from : LocalDate.of(year, 1, 1);
        LocalDate last = to != null ? to : LocalDate.of(year, 12, 31);

        return holidayRepository.findHolidays(schoolId, first, last).stream()
                .map(holiday -> new HolidayResponse(
                        holiday.getId(), holiday.getHolidayDate(), holiday.getHolidayName()))
                .toList();
    }

    @Override
    @Transactional
    public int addHolidays(Long schoolId, Long userId, CreateHolidayRequest request) {

        lockSchool(schoolId);

        int leaves = holidayRepository.giveBackLeaveDays(
                schoolId, request.startDate(), request.lastDate());

        int added = holidayRepository.addHolidays(
                schoolId, request.startDate(), request.lastDate(),
                HrmsErrors.clean(request.holidayName()), userId);

        if (added == 0) {
            throw HrmsErrors.conflict("These dates are already holidays.");
        }

        log.info("Holidays added. schoolId={}, days={}, changedLeaves={}, by={}",
                schoolId, added, leaves, userId);

        return added;
    }

    @Override
    @Transactional
    public void deleteHoliday(Long schoolId, Long userId, Long holidayId) {

        lockSchool(schoolId);

        int leaves = holidayRepository.takeBackLeaveDay(schoolId, holidayId);

        if (holidayRepository.deleteHoliday(schoolId, holidayId) == 0) {
            throw HrmsErrors.notFound("The holiday was not found.");
        }

        log.info("Holiday removed. holidayId={}, schoolId={}, changedLeaves={}, by={}",
                holidayId, schoolId, leaves, userId);
    }


    // Must be the first query when holidays change. Leave requests of the school then
    // wait, so none is counted with the old holidays.

    private void lockSchool(Long schoolId) {
        schoolRepository.lockSchool(schoolId).orElseThrow(HrmsErrors::schoolNotFound);
    }
}
