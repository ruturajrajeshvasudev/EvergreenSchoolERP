package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.ClassResultsResponse;
import com.example.evergreenschool.dto.ReportCardResponse;
import com.example.evergreenschool.security.ExamActor;

public interface ExamResultService {

    ClassResultsResponse getClassResults(
            Long schoolId, Long examId, Long classId, ExamActor actor);

    ReportCardResponse getReportCard(
            Long schoolId, Long examId, Long studentId, ExamActor actor);
}
