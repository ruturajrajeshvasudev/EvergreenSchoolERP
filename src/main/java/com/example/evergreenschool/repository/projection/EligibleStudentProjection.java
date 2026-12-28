package com.example.evergreenschool.repository.projection;

public interface EligibleStudentProjection {

    Long getStudentId();

    String getAdmissionNumber();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    String getSectionName();

    String getRollNumber();

    Integer getFeeCount();

    Integer getAssignedCount();
}
