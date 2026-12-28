package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.UserStatus;

public interface SubjectProjection {

    Long getId();

    Long getClassId();

    String getClassName();

    String getSectionName();

    String getSubjectName();

    String getSubjectCode();

    String getDepartment();

    AcademicRecordStatus getStatus();

    Long getTeacherId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    UserStatus getTeacherStatus();
}
