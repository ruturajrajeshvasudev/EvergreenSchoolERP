package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.*;

import java.time.LocalDate;
import java.util.List;

public interface HrmsSetupService {

    HrmsSettingsResponse getSettings(Long schoolId);

    void saveSettings(Long schoolId, Long userId, HrmsSettingsRequest request);

    List<LeaveTypeResponse> getLeaveTypes(Long schoolId);

    void createLeaveType(Long schoolId, Long userId, CreateLeaveTypeRequest request);

    void updateLeaveType(Long schoolId, Long userId, Long typeId, UpdateLeaveTypeRequest request);

    List<HolidayResponse> getHolidays(Long schoolId, LocalDate from, LocalDate to);

    int addHolidays(Long schoolId, Long userId, CreateHolidayRequest request);

    void deleteHoliday(Long schoolId, Long userId, Long holidayId);
}
