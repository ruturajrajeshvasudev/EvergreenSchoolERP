package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.GradeRangeDto;
import com.example.evergreenschool.dto.GradesResponse;
import com.example.evergreenschool.dto.SetGradesRequest;
import com.example.evergreenschool.repository.GradeRangeRepository;
import com.example.evergreenschool.repository.projection.GradeRangeProjection;
import com.example.evergreenschool.service.ExamGradeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExamGradeServiceImpl implements ExamGradeService {

    private final GradeRangeRepository gradeRepository;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // GET

    @Override
    public GradesResponse getGrades(Long schoolId, Long yearId) {

        List<GradeRangeProjection> rows = findGrades(schoolId, yearId);

        return new GradesResponse(
                rows.get(0).getAcademicYearId(),
                rows.get(0).getYearName(),
                toGrades(rows));
    }

    private List<GradeRangeProjection> findGrades(Long schoolId, Long yearId) {

        List<GradeRangeProjection> rows = gradeRepository.findGrades(schoolId, yearId);

        if (rows.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        return rows;
    }

    private static List<GradeRangeDto> toGrades(List<GradeRangeProjection> rows) {

        return rows.stream()
                .filter(row -> row.getGradeName() != null)
                .map(row -> new GradeRangeDto(
                        row.getGradeName(), ExamMapper.plain(row.getMinPercentage())))
                .toList();
    }


    // SET ALL GRADES OF A YEAR. Report cards work out the grade each time, so changing the
    // grades also changes those of locked classes. That needs a confirmation.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void setGrades(
            Long schoolId, Long yearId, Long userId,
            SetGradesRequest request, boolean changeLockedResults) {

        List<GradeRangeDto> grades = checkedGrades(request);

        Long lockedYear = gradeRepository.lockYear(schoolId, yearId)
                .orElseThrow(() -> errors.yearNotFound(yearId));
        List<GradeRangeProjection> rows = findGrades(schoolId, lockedYear);
        List<GradeRangeDto> saved = toGrades(rows);

        if (AcademicErrors.isArchived(rows.get(0).getYearStatus())) {
            throw errors.archived();
        }

        if (saved.equals(grades)) {
            return;
        }

        if (!saved.isEmpty() && !changeLockedResults) {

            int locked = gradeRepository.countLockedClasses(lockedYear);

            if (locked > 0) {
                throw errors.conflict("This also changes the grades on the report cards of "
                        + locked + (locked == 1 ? " locked class" : " locked classes")
                        + ". Please confirm the change.");
            }
        }

        gradeRepository.deleteGrades(lockedYear);

        try {
            gradeRepository.addGrades(
                    schoolId, lockedYear, jsonMapper.writeValueAsString(grades), userId);
        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, "Every grade can be used only once.");
        }

        log.info("Grades saved. schoolId={}, yearId={}, grades={}, by={}",
                schoolId, lockedYear, grades.size(), userId);
    }

    private static List<GradeRangeDto> checkedGrades(SetGradesRequest request) {

        List<GradeRangeDto> grades = request.grades().stream()
                .map(range -> new GradeRangeDto(
                        AcademicErrors.clean(range.grade()),
                        ExamMapper.plain(range.minPercentage())))
                .sorted(Comparator.comparing(GradeRangeDto::minPercentage).reversed())
                .toList();

        if (count(grades, range -> range.grade().toLowerCase(Locale.ROOT)) < grades.size()) {
            throw HrmsErrors.badRequest("Every grade can be used only once.");
        }

        if (count(grades, GradeRangeDto::minPercentage) < grades.size()) {
            throw HrmsErrors.badRequest("Two grades cannot start at the same percentage.");
        }

        if (grades.get(grades.size() - 1).minPercentage().signum() != 0) {
            throw HrmsErrors.badRequest(
                    "The lowest grade must start at 0, so that every student gets a grade.");
        }

        return grades;
    }

    private static long count(List<GradeRangeDto> grades, Function<GradeRangeDto, Object> key) {
        return grades.stream().map(key).distinct().count();
    }
}
