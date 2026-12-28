package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.CreateSubjectRequest;
import com.example.evergreenschool.dto.SubjectResponse;
import com.example.evergreenschool.dto.TeacherOptionResponse;
import com.example.evergreenschool.dto.UpdateSubjectRequest;

import java.util.List;

public interface SubjectService {

    // No yearId means the current year

    List<SubjectResponse> getSubjects(Long schoolId, Long yearId);

    List<SubjectResponse> getMySubjects(Long schoolId, Long userId);

    List<SubjectResponse> getSubjectsOfTeacher(Long schoolId, Long teacherId);

    List<TeacherOptionResponse> getTeachers(Long schoolId);

    void createSubject(Long schoolId, Long userId, CreateSubjectRequest request);

    void updateSubject(Long schoolId, Long userId, Long subjectId, UpdateSubjectRequest request);

    void assignTeacher(Long schoolId, Long userId, Long subjectId, Long teacherId);
}
