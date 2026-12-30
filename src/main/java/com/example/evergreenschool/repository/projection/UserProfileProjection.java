package com.example.evergreenschool.repository.projection;

/**
 * One row for every module of every active role of the user. The role and
 * module are null where the user has none.
 */
public interface UserProfileProjection {

    Long getId();

    String getUsername();

    String getFirstName();

    String getLastName();

    String getEmail();

    String getMobile();

    Long getSchoolId();

    String getSchoolName();

    Integer getMustChangePassword();

    Integer getManager();

    Integer getHrmsEnabled();

    Integer getAttendanceEnabled();

    Integer getTimetableEnabled();

    Integer getExaminationEnabled();

    // JSON list of ClassTeacherOfResponse. Null if the user is no class teacher.
    String getClassTeacherOf();

    // Null if nobody is stored as the reporting manager

    Long getSupervisorId();

    String getSupervisorEmployeeCode();

    String getSupervisorFirstName();

    String getSupervisorLastName();

    String getSupervisorDepartment();

    String getSupervisorDesignation();

    Long getRoleId();

    String getRoleName();

    String getModuleKey();

    String getModuleName();
}
