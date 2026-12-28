package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamResult;
import com.example.evergreenschool.domain.ExamStatus;
import com.example.evergreenschool.dto.GradeRangeDto;
import com.example.evergreenschool.dto.SaveExamMarksRequest;
import com.example.evergreenschool.dto.SaveExamMarksRequest.Mark;
import com.example.evergreenschool.dto.SaveExamMarksResponse;
import com.example.evergreenschool.dto.SetGradesRequest;
import com.example.evergreenschool.dto.StudentResultResponse;
import com.example.evergreenschool.repository.AcademicYearRepository;
import com.example.evergreenschool.repository.ExamClassRepository;
import com.example.evergreenschool.repository.ExamMarkRepository;
import com.example.evergreenschool.repository.ExamRepository;
import com.example.evergreenschool.repository.ExamSubjectRepository;
import com.example.evergreenschool.repository.GradeRangeRepository;
import com.example.evergreenschool.repository.projection.ExamClassProjection;
import com.example.evergreenschool.repository.projection.ExamMarkProjection;
import com.example.evergreenschool.repository.projection.ExamResultProjection;
import com.example.evergreenschool.security.ExamActor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ExamServicesTest {

    private static final ExamActor CLASS_TEACHER = new ExamActor(21L, false);
    private static final ExamActor SUBJECT_TEACHER = new ExamActor(22L, false);
    private static final ExamActor SOMEBODY = new ExamActor(23L, false);
    private static final ExamActor SUPER_ADMIN = new ExamActor(9L, true);

    private final ExamClassRepository classes = mock(ExamClassRepository.class);
    private final ExamMarkRepository marks = mock(ExamMarkRepository.class);
    private final GradeRangeRepository grades = mock(GradeRangeRepository.class);
    private final AcademicErrors errors = new AcademicErrors(mock(AcademicYearRepository.class));
    private final JsonMapper json = new JsonMapper();
    private final ExamClassProjection details = mock(ExamClassProjection.class);
    private final ExamMarkProjection asha = mock(ExamMarkProjection.class);

    private final ExamMarkServiceImpl service = new ExamMarkServiceImpl(
            mock(ExamRepository.class), classes, mock(ExamSubjectRepository.class), marks,
            errors, json);

    // Exam 3, class 5, subject 7 out of 50 without practical, and student 101 with 42

    @BeforeEach
    void oneClass() {

        when(details.getExamId()).thenReturn(3L);
        when(details.getClassId()).thenReturn(5L);
        when(details.getClassTeacherId()).thenReturn(CLASS_TEACHER.userId());
        when(details.getExamStatus()).thenReturn(ExamStatus.OPEN);
        when(details.getClassStatus()).thenReturn(ExamClassStatus.OPEN);
        when(details.getYearStatus()).thenReturn(AcademicYearStatus.CURRENT);
        when(classes.lockClass(1L, 3L, 5L)).thenReturn(Optional.of(details));

        when(asha.getSubjectName()).thenReturn("Maths");
        when(asha.getTeacherId()).thenReturn(SUBJECT_TEACHER.userId());
        when(asha.getExamSubjectId()).thenReturn(70L);
        when(asha.getTheoryMaxMarks()).thenReturn(new BigDecimal("50.00"));
        when(asha.getPracticalMaxMarks()).thenReturn(null);
        when(asha.getStudentId()).thenReturn(101L);
        when(asha.getFirstName()).thenReturn("Asha");
        when(asha.getTheoryMarks()).thenReturn(new BigDecimal("42.00"));
        when(asha.getPracticalMarks()).thenReturn(null);
        when(asha.getSavedAt()).thenReturn(LocalDateTime.now());
        when(marks.findMarks(3L, 5L, 7L)).thenReturn(List.of(asha));
    }

    @Test
    void theClassTeacherTheSubjectTeacherAndTheSuperAdminEnterMarks() {
        assertStatus(403, () -> save(SOMEBODY, theory("40")));
        verify(marks, never()).saveMarks(anyLong(), anyLong(), any(), anyLong());
        for (ExamActor actor : List.of(CLASS_TEACHER, SUBJECT_TEACHER, SUPER_ADMIN)) {
            save(actor, theory("40"));
            verify(marks).saveMarks(eq(70L), eq(1L), contains("\"theory\":40"), eq(actor.userId()));
        }
    }

    @Test
    void aSubjectTeacherCannotLock() {
        assertStatus(403, () -> service.lockClass(1L, 3L, 5L, SUBJECT_TEACHER));
        verify(classes, never()).saveLock(any(), any(), any(), any());
    }

    @Test
    void nothingIsSavedInALockedClassADraftOrAnArchivedYear() {
        when(details.getClassStatus()).thenReturn(ExamClassStatus.LOCKED);
        assertStatus(409, () -> save(SUPER_ADMIN, theory("40")));
        when(details.getClassStatus()).thenReturn(ExamClassStatus.OPEN);
        when(details.getExamStatus()).thenReturn(ExamStatus.DRAFT);
        assertStatus(409, () -> save(SUPER_ADMIN, theory("40")));
        assertStatus(403, () -> save(CLASS_TEACHER, theory("40")));
        when(details.getExamStatus()).thenReturn(ExamStatus.OPEN);
        when(details.getYearStatus()).thenReturn(AcademicYearStatus.ARCHIVED);
        assertStatus(409, () -> save(CLASS_TEACHER, theory("40")));
        verify(marks, never()).saveMarks(anyLong(), anyLong(), any(), anyLong());
    }

    @Test
    void wrongMarksAreRefused() {
        assertEquals("The marks are more than the maximum for: Asha.",
                assertStatus(400, () -> save(CLASS_TEACHER, theory("50.01"))).getReason());
        assertStatus(400, () -> save(CLASS_TEACHER,
                new Mark(101L, BigDecimal.ONE, true, null, null, null)));
        assertStatus(400, () -> save(CLASS_TEACHER,
                new Mark(101L, BigDecimal.ONE, null, null, null, true)));
        assertStatus(400, () -> save(CLASS_TEACHER,
                new Mark(101L, null, null, BigDecimal.ONE, null, null)));
        assertStatus(400, () -> save(CLASS_TEACHER,
                new Mark(999L, BigDecimal.ONE, null, null, null, null)));
        assertStatus(400, () -> save(CLASS_TEACHER, theory("40"), theory("41")));
        verify(marks, never()).saveMarks(anyLong(), anyLong(), any(), anyLong());
    }

    @Test
    void unchangedMarksAreNotSavedAgainAndEmptyOnesAreRemoved() {
        assertEquals(1, save(CLASS_TEACHER, theory("42")).entered());
        verify(marks, never()).saveMarks(anyLong(), anyLong(), any(), anyLong());
        assertEquals(0, save(CLASS_TEACHER,
                new Mark(101L, null, null, null, null, null)).entered());
        verify(marks).deleteMarks(70L, List.of(101L));
    }

    @Test
    void totalsPercentageAndGrades() {
        StudentResultResponse result = calculate(
                row("42", false, "50", "18", null, false, null, null, false),
                row("38.5", false, "70", "25", "28", false, "30", "10", false),
                row(null, false, "50", "18", null, false, null, null, true));
        assertEquals(new BigDecimal("108.5"), result.totalMarks());
        assertEquals(new BigDecimal("150"), result.totalMaxMarks());
        assertEquals(new BigDecimal("72.33"), result.percentage());
        assertEquals("B", result.grade());
        assertEquals(ExamResult.PASS, result.result());
        assertEquals("A", result.subjects().get(0).grade());
        assertEquals(new BigDecimal("66.5"), result.subjects().get(1).marks());
        assertEquals(ExamResult.NOT_APPLICABLE, result.subjects().get(2).result());
        assertNull(result.subjects().get(2).maxMarks());
    }

    @Test
    void failsWhenOnePartIsBelowItsPassingMarksOrAbsent() {
        assertEquals(ExamResult.PASS, calculate(
                row("18", false, "50", "18", null, false, null, null, false)).result());
        assertEquals(ExamResult.FAIL, calculate(
                row("17.99", false, "50", "18", null, false, null, null, false)).result());
        assertEquals(ExamResult.FAIL, calculate(
                row("70", false, "70", "25", "9", false, "30", "10", false)).result());
        StudentResultResponse absent = calculate(
                row(null, true, "50", "0", null, false, null, null, false));
        assertEquals(ExamResult.FAIL, absent.result());
        assertEquals("C", absent.grade());
        assertEquals(BigDecimal.ZERO, absent.totalMarks());
    }

    @Test
    void aStudentWithoutAnySubjectHasNoPercentage() {
        StudentResultResponse result = calculate(
                row(null, false, "50", "18", null, false, null, null, true));
        assertEquals(ExamResult.NOT_APPLICABLE, result.result());
        assertNull(result.percentage());
        assertNull(result.grade());
    }

    @Test
    void theGradeUsesTheRoundedPercentage() {
        // 799.95 of 1000 is 79.995, shown as 80
        assertEquals("A", calculate(
                row("799.95", false, "1000", "0", null, false, null, null, false)).grade());
        assertEquals("B", calculate(
                row("799.94", false, "1000", "0", null, false, null, null, false)).grade());
    }

    @Test
    void wrongGradesNeverReachTheDatabase() {
        ExamGradeServiceImpl service = new ExamGradeServiceImpl(grades, errors, json);
        for (SetGradesRequest request : List.of(
                new SetGradesRequest(List.of(grade("A", "0"), grade(" a ", "50"))),
                new SetGradesRequest(List.of(grade("A", "0"), grade("B", "0.00"))),
                new SetGradesRequest(List.of(grade("A", "50"), grade("B", "1"))))) {
            assertStatus(400, () -> service.setGrades(1L, null, 9L, request, true));
        }
        verifyNoInteractions(grades);
    }

    private SaveExamMarksResponse save(
            ExamActor actor, Mark... sent) {
        return service.saveMarks(1L, 3L, 5L, 7L, actor,
                new SaveExamMarksRequest(Arrays.asList(sent)));
    }

    private static Mark theory(String theory) {
        return new Mark(101L, new BigDecimal(theory), null, null, null, null);
    }

    private static GradeRangeDto grade(String name, String minPercentage) {
        return new GradeRangeDto(name, new BigDecimal(minPercentage));
    }

    private static StudentResultResponse calculate(ExamResultProjection... rows) {
        return new ExamResultCalculator(List.of(
                grade("A", "80"), grade("B", "60"), grade("C", "0"))).calculate(List.of(rows));
    }

    private static ExamResultProjection row(
            String theory, boolean theoryAbsent, String theoryMax, String theoryPassing,
            String practical, boolean practicalAbsent, String practicalMax,
            String practicalPassing, boolean notApplicable) {

        ExamResultProjection row = mock(ExamResultProjection.class);
        when(row.getTheoryMarks()).thenReturn(number(theory));
        when(row.getTheoryAbsent()).thenReturn(theoryAbsent);
        when(row.getTheoryMaxMarks()).thenReturn(number(theoryMax));
        when(row.getTheoryPassingMarks()).thenReturn(number(theoryPassing));
        when(row.getPracticalMarks()).thenReturn(number(practical));
        when(row.getPracticalAbsent()).thenReturn(practicalAbsent);
        when(row.getPracticalMaxMarks()).thenReturn(number(practicalMax));
        when(row.getPracticalPassingMarks()).thenReturn(number(practicalPassing));
        when(row.getNotApplicable()).thenReturn(notApplicable);
        return row;
    }

    private static BigDecimal number(String text) {
        return text == null ? null : new BigDecimal(text);
    }

    private static ResponseStatusException assertStatus(int status, Executable call) {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class, call);
        assertEquals(status, exception.getStatusCode().value());
        return exception;
    }
}
