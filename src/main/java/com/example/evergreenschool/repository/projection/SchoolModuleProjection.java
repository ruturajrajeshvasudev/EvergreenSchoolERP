package com.example.evergreenschool.repository.projection;

public interface SchoolModuleProjection {

    Long getId();

    String getSchoolId();

    Long getModuleId();

    String getModuleKey();

    String getModuleName();

    String getStatus();
}