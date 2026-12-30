package com.example.evergreenschool.repository.projection;

/**
 * One row per module the user's roles can use.
 * A user without any module has a single row with a null moduleKey.
 */
public interface AuthenticatedUserProjection {
    Long getUserId();

    String getUsername();

    Long getSchoolId();

    String getModuleKey();

    // 1 if the school has purchased HRMS, also when the user has no role
    Integer getHrmsEnabled();

    // The same for TIMETABLE_MGMT
    Integer getTimetableEnabled();

    // The same for EXAMINATION
    Integer getExaminationEnabled();

    // 1 if this row belongs to the fixed Super Admin role
    Integer getSuperAdmin();

    // 1 while the password was set by somebody else
    Integer getMustChangePassword();
}
