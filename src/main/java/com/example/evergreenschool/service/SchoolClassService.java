package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.CreateClassRequest;
import com.example.evergreenschool.dto.SchoolClassResponse;
import com.example.evergreenschool.dto.UpdateClassRequest;

import java.util.List;

public interface SchoolClassService {

    // No yearId means the current year

    List<SchoolClassResponse> getClasses(Long schoolId, Long yearId);

    void createClass(Long schoolId, Long userId, CreateClassRequest request);

    void updateClass(Long schoolId, Long userId, Long classId, UpdateClassRequest request);

    void assignClassTeacher(Long schoolId, Long userId, Long classId, Long teacherId);
}
