package com.example.evergreenschool.dto;

import java.util.List;

/**
 * The logged-in user, with everything the UI needs to build the menu.
 */
public record UserProfileResponse(

        Long id,
        String username,
        String firstName,
        String lastName,
        String email,
        String mobile,
        Long schoolId,
        String schoolName,
        boolean itAdmin,
        // Somebody else set the password. Everything except changing it answers 403.
        boolean mustChangePassword,
        // Has a team, so the UI shows the leave approvals
        boolean manager,
        // The school has purchased HRMS, so the UI shows the employee's own leave and
        // attendance. HR is somebody with HRMS in modules.
        boolean hrmsEnabled,
        // The school has purchased ATTENDANCE. With classTeacher, the UI shows the
        // attendance of the classes in classTeacherOf.
        boolean attendanceEnabled,
        // The school has purchased TIMETABLE_MGMT, so the UI shows the timetables
        boolean timetableEnabled,
        // The school has purchased EXAMINATION, so the UI shows the exams to the Super Admin
        // and to teachers
        boolean examinationEnabled,
        boolean classTeacher,
        // Empty if the user is not a class teacher in the current year
        List<ClassTeacherOfResponse> classTeacherOf,
        // Null for the Super Admin and the IT admin
        Supervisor supervisor,
        List<Role> roles,
        List<Module> modules

) {

    public record Supervisor(
            Long id,
            String employeeCode,
            String firstName,
            String lastName,
            String department,
            String designation) {
    }

    public record Role(Long id, String roleName) {
    }

    public record Module(String moduleKey, String moduleName) {
    }
}
