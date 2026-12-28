package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamResult;
import com.example.evergreenschool.dto.ClassResultsResponse;
import com.example.evergreenschool.dto.GradeRangeDto;
import com.example.evergreenschool.dto.ReportCardResponse;
import com.example.evergreenschool.dto.ReportHeaderResponse;
import com.example.evergreenschool.dto.StudentResultResponse;
import com.example.evergreenschool.repository.ExamClassRepository;
import com.example.evergreenschool.repository.ExamMarkRepository;
import com.example.evergreenschool.repository.projection.ExamResultHeaderProjection;
import com.example.evergreenschool.repository.projection.ExamResultProjection;
import com.example.evergreenschool.security.ExamActor;
import com.example.evergreenschool.service.ExamResultService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The report cards, only for a locked class. The UI makes the PDF from them.
 */
@Service
@RequiredArgsConstructor
public class ExamResultServiceImpl implements ExamResultService {

    private final ExamClassRepository classRepository;
    private final ExamMarkRepository markRepository;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // A WHOLE CLASS

    @Override
    public ClassResultsResponse getClassResults(
            Long schoolId, Long examId, Long classId, ExamActor actor) {

        ExamResultHeaderProjection details = findLocked(schoolId, examId, classId, null, actor);
        List<GradeRangeDto> grades = readGrades(details.getGrades());
        List<StudentResultResponse> students = calculate(details, null, grades);

        return new ClassResultsResponse(
                header(details, grades),
                students.size(),
                count(students, ExamResult.PASS),
                count(students, ExamResult.FAIL),
                students);
    }

    private static int count(List<StudentResultResponse> students, ExamResult result) {
        return (int) students.stream()
                .filter(student -> student.result() == result)
                .count();
    }


    // ONE STUDENT

    @Override
    public ReportCardResponse getReportCard(
            Long schoolId, Long examId, Long studentId, ExamActor actor) {

        ExamResultHeaderProjection details = findLocked(schoolId, examId, null, studentId, actor);
        List<GradeRangeDto> grades = readGrades(details.getGrades());

        // Empty for somebody who joined the class after it was locked
        StudentResultResponse student = calculate(details, studentId, grades).stream()
                .findFirst()
                .orElseThrow(() -> errors.notFound("This student has no result in this exam."));

        return new ReportCardResponse(header(details, grades), student);
    }


    // CHECKS

    private ExamResultHeaderProjection findLocked(
            Long schoolId, Long examId, Long classId, Long studentId, ExamActor actor) {

        ExamResultHeaderProjection details = ExamAccess.requireVisible(
                classRepository.findResultHeader(schoolId, examId, classId, studentId), actor);

        ExamAccess.requireManager(details, actor);

        if (details.getClassStatus() != ExamClassStatus.LOCKED) {
            throw errors.conflict(
                    "The report cards are ready once the class teacher has locked the marks.");
        }

        return details;
    }


    // HELPERS

    private List<StudentResultResponse> calculate(
            ExamResultHeaderProjection details, Long studentId, List<GradeRangeDto> grades) {

        ExamResultCalculator calculator = new ExamResultCalculator(grades);

        // The order of the query stays
        Map<Long, List<ExamResultProjection>> rows = markRepository
                .findResults(details.getExamId(), details.getClassId(), studentId).stream()
                .collect(Collectors.groupingBy(
                        ExamResultProjection::getStudentId, LinkedHashMap::new,
                        Collectors.toList()));

        return rows.values().stream().map(calculator::calculate).toList();
    }

    private List<GradeRangeDto> readGrades(String json) {

        return json == null ? List.of() : Arrays.stream(
                        jsonMapper.readValue(json, GradeRangeDto[].class))
                .map(range -> new GradeRangeDto(
                        range.grade(), ExamMapper.plain(range.minPercentage())))
                .sorted(Comparator.comparing(GradeRangeDto::minPercentage).reversed())
                .toList();
    }

    private static ReportHeaderResponse header(
            ExamResultHeaderProjection details, List<GradeRangeDto> grades) {

        return new ReportHeaderResponse(
                new ReportHeaderResponse.School(
                        details.getSchoolName(),
                        details.getSchoolBoard(),
                        details.getAddressLine1(),
                        details.getAddressLine2(),
                        details.getCity(),
                        details.getState(),
                        details.getPincode(),
                        details.getContactNumber()),
                details.getExamId(),
                details.getExamName(),
                details.getStartDate(),
                details.getEndDate(),
                ExamMapper.classDetails(details),
                ExamMapper.classTeacher(details),
                details.getLockedAt(),
                grades);
    }
}
