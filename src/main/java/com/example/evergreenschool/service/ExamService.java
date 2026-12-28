package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.CreateExamRequest;
import com.example.evergreenschool.dto.CreateExamResponse;
import com.example.evergreenschool.dto.ExamProgressResponse;
import com.example.evergreenschool.dto.ExamSummaryResponse;
import com.example.evergreenschool.dto.UpdateExamRequest;
import com.example.evergreenschool.security.ExamActor;

import java.util.List;

public interface ExamService {

    List<ExamSummaryResponse> getExams(Long schoolId, Long yearId, ExamActor actor);

    ExamProgressResponse getExam(Long schoolId, Long examId);

    CreateExamResponse createExam(Long schoolId, Long userId, CreateExamRequest request);

    void updateExam(Long schoolId, Long userId, Long examId, UpdateExamRequest request);

    void openExam(Long schoolId, Long userId, Long examId);

    void deleteExam(Long schoolId, Long userId, Long examId);

    void reopenClass(Long schoolId, Long userId, Long examId, Long classId);
}
