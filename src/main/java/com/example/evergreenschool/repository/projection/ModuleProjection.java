package com.example.evergreenschool.repository.projection;

public interface ModuleProjection {

    Long getId();

    String getModuleKey();

    String getModuleName();

    String getStatus();

    String getDescription();

    Boolean getAlwaysIncluded();
}