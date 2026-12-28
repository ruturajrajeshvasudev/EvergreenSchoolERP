package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.ExamResult;
import com.example.evergreenschool.dto.GradeRangeDto;
import com.example.evergreenschool.dto.StudentResultResponse;
import com.example.evergreenschool.repository.projection.ExamResultProjection;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Works out totals, percentages, grades and pass or fail from the marks of one student.
 */
final class ExamResultCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    // The highest first
    private final List<GradeRangeDto> grades;

    ExamResultCalculator(List<GradeRangeDto> grades) {
        this.grades = grades;
    }


    // One row per subject of the same student

    StudentResultResponse calculate(List<ExamResultProjection> rows) {

        ExamResultProjection student = rows.get(0);
        List<StudentResultResponse.Subject> subjects = rows.stream().map(this::subject).toList();

        BigDecimal marks = BigDecimal.ZERO;
        BigDecimal maxMarks = BigDecimal.ZERO;
        boolean failed = false;

        for (StudentResultResponse.Subject subject : subjects) {
            if (subject.result() != ExamResult.NOT_APPLICABLE) {
                marks = marks.add(subject.marks());
                maxMarks = maxMarks.add(subject.maxMarks());
                failed |= subject.result() == ExamResult.FAIL;
            }
        }

        boolean applies = maxMarks.signum() > 0;
        BigDecimal percentage = applies ? percentage(marks, maxMarks) : null;

        return new StudentResultResponse(
                student.getStudentId(),
                student.getAdmissionNumber(),
                student.getRollNumber(),
                ExamMapper.name(student.getFirstName(), student.getMiddleName(),
                        student.getLastName()),
                student.getGender(),
                student.getDateOfBirth(),
                student.getGuardianName(),
                subjects,
                applies ? ExamMapper.plain(marks) : null,
                applies ? ExamMapper.plain(maxMarks) : null,
                percentage,
                grade(percentage),
                !applies ? ExamResult.NOT_APPLICABLE
                        : failed ? ExamResult.FAIL : ExamResult.PASS);
    }

    private StudentResultResponse.Subject subject(ExamResultProjection row) {

        boolean applies = !Boolean.TRUE.equals(row.getNotApplicable());

        StudentResultResponse.Part theory = part(
                row.getTheoryMarks(), row.getTheoryAbsent(),
                row.getTheoryMaxMarks(), row.getTheoryPassingMarks());
        StudentResultResponse.Part practical = part(
                row.getPracticalMarks(), row.getPracticalAbsent(),
                row.getPracticalMaxMarks(), row.getPracticalPassingMarks());

        BigDecimal marks = applies ? marks(theory).add(marks(practical)) : null;
        BigDecimal maxMarks = applies ? maxMarks(theory).add(maxMarks(practical)) : null;
        BigDecimal percentage = applies ? percentage(marks, maxMarks) : null;

        return new StudentResultResponse.Subject(
                row.getSubjectId(),
                row.getSubjectName(),
                row.getSubjectCode(),
                theory,
                practical,
                ExamMapper.plain(marks),
                ExamMapper.plain(maxMarks),
                percentage,
                grade(percentage),
                !applies ? ExamResult.NOT_APPLICABLE
                        : passed(theory) && passed(practical) ? ExamResult.PASS : ExamResult.FAIL);
    }

    private static StudentResultResponse.Part part(
            BigDecimal marks, Boolean absent, BigDecimal maxMarks, BigDecimal passingMarks) {

        return maxMarks == null ? null : new StudentResultResponse.Part(
                ExamMapper.plain(marks),
                Boolean.TRUE.equals(absent),
                ExamMapper.plain(maxMarks),
                ExamMapper.plain(passingMarks));
    }


    // Absent counts as 0, and is never a pass, also when the passing marks are 0

    private static BigDecimal marks(StudentResultResponse.Part part) {
        return part == null || part.marks() == null ? BigDecimal.ZERO : part.marks();
    }

    private static BigDecimal maxMarks(StudentResultResponse.Part part) {
        return part == null ? BigDecimal.ZERO : part.maxMarks();
    }

    private static boolean passed(StudentResultResponse.Part part) {
        return part == null
                || (part.marks() != null && part.marks().compareTo(part.passingMarks()) >= 0);
    }


    // The grade uses the same rounded percentage that is shown

    private static BigDecimal percentage(BigDecimal marks, BigDecimal maxMarks) {
        return ExamMapper.plain(
                marks.multiply(HUNDRED).divide(maxMarks, 2, RoundingMode.HALF_UP));
    }

    private String grade(BigDecimal percentage) {

        return percentage == null ? null : grades.stream()
                .filter(range -> percentage.compareTo(range.minPercentage()) >= 0)
                .map(GradeRangeDto::grade)
                .findFirst()
                .orElse(null);
    }
}
