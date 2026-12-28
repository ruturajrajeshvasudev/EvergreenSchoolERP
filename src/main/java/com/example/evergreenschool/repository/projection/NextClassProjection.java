package com.example.evergreenschool.repository.projection;

public interface NextClassProjection {

    Long getClassId();

    String getClassName();

    String getSectionName();

    Integer getCapacity();

    Integer getStudents();
}
