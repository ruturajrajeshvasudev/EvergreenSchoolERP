package com.example.evergreenschool.repository.projection;

import java.time.LocalDate;

public interface LeaveApplicantProjection {

    Long getSchoolId();

    Long getReportingManagerId();

    LocalDate getJoiningDate();

    LocalDate getRelievingDate();
}
