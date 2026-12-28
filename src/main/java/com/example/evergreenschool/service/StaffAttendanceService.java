package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.AttendanceSheetResponse;
import com.example.evergreenschool.dto.MonthlyAttendanceResponse;
import com.example.evergreenschool.dto.MyAttendanceResponse;
import com.example.evergreenschool.dto.SaveAttendanceRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.time.YearMonth;

public interface StaffAttendanceService {

    // A null date or month means today or this month

    AttendanceSheetResponse getSheet(Long schoolId, LocalDate date);

    void save(Long schoolId, Long userId, SaveAttendanceRequest request);

    Page<MonthlyAttendanceResponse> getReport(Long schoolId, YearMonth month, Pageable pageable);

    MyAttendanceResponse getMyAttendance(AuthenticatedUser actor, YearMonth month);
}
