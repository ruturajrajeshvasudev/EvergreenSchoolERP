package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AttendanceMark;

import java.time.LocalDate;

public interface AttendanceMarkProjection {

    Long getUserId();

    LocalDate getAttendanceDate();

    AttendanceMark getStatus();
}
