package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.ExamClassResponse;
import com.example.evergreenschool.dto.ExamMarksResponse;
import com.example.evergreenschool.dto.SaveExamMarksRequest;
import com.example.evergreenschool.dto.SaveExamMarksResponse;
import com.example.evergreenschool.dto.SetExamSubjectsRequest;
import com.example.evergreenschool.security.ExamActor;

public interface ExamMarkService {

    ExamClassResponse getClass(Long schoolId, Long examId, Long classId, ExamActor actor);

    void setSubjects(
            Long schoolId, Long examId, Long classId, ExamActor actor,
            SetExamSubjectsRequest request, boolean removeMarks);

    ExamMarksResponse getMarks(
            Long schoolId, Long examId, Long classId, Long subjectId, ExamActor actor);

    SaveExamMarksResponse saveMarks(
            Long schoolId, Long examId, Long classId, Long subjectId, ExamActor actor,
            SaveExamMarksRequest request);

    void lockClass(Long schoolId, Long examId, Long classId, ExamActor actor);
}
