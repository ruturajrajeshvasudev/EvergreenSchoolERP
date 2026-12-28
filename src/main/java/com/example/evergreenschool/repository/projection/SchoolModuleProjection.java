package com.example.evergreenschool.repository.projection;

public interface SchoolModuleProjection {

    Long getId();

    Long getSchoolId();

    Long getModuleId();

    String getModuleKey();

    String getModuleName();

    String getStatus();
}