package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.UserStatus;

public interface SchoolClassProjection {

    Long getId();

    Long getAcademicYearId();

    String getClassName();

    String getSectionName();

    String getRoom();

    Integer getDisplayOrder();

    Integer getSectionCapacity();

    AcademicRecordStatus getStatus();

    Long getTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();
}
