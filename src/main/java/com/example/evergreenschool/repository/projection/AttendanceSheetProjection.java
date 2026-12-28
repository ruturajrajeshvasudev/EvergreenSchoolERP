package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AttendanceMark;
import com.example.evergreenschool.domain.StaffType;

public interface AttendanceSheetProjection {

    Long getId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    String getDepartment();

    String getDesignation();

    StaffType getStaffType();

    AttendanceMark getMark();

    String getLeaveType();

    Boolean getHalfDayLeave();
}
