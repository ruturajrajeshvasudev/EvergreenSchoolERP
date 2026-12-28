package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.PromotionDecision;
import com.example.evergreenschool.domain.PromotionStatus;
import com.example.evergreenschool.dto.ApprovePromotionRequest;
import com.example.evergreenschool.dto.PromotionDecisionRequest;
import com.example.evergreenschool.dto.PromotionRequest;
import com.example.evergreenschool.dto.PromotionResponse;
import com.example.evergreenschool.repository.AcademicYearRepository;
import com.example.evergreenschool.repository.ExamMarkRepository;
import com.example.evergreenschool.repository.PromotionRepository;
import com.example.evergreenschool.repository.projection.ExamResultProjection;
import com.example.evergreenschool.repository.projection.NextClassProjection;
import com.example.evergreenschool.repository.projection.PromotionClassProjection;
import com.example.evergreenschool.repository.projection.PromotionStudentProjection;
import com.example.evergreenschool.security.ExamActor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PromotionServiceImplTest {

    private static final ExamActor CLASS_TEACHER = new ExamActor(21L, false);
    private static final ExamActor SOMEBODY = new ExamActor(22L, false);
    private static final ExamActor SUPER_ADMIN = new ExamActor(9L, true);
    private static final LocalDateTime SENT_AT = LocalDateTime.of(2027, 3, 28, 11, 20);

    private final PromotionRepository promotions = mock(PromotionRepository.class);
    private final ExamMarkRepository marks = mock(ExamMarkRepository.class);
    private final PromotionClassProjection details = mock(PromotionClassProjection.class);
    private final PromotionStudentProjection asha = student(101L, "Asha");
    private final PromotionStudentProjection ravi = student(102L, "Ravi");

    private final PromotionServiceImpl service = new PromotionServiceImpl(promotions, marks,
            new AcademicErrors(mock(AcademicYearRepository.class)), new JsonMapper());

    // Class 9 A (5) with Asha, who passed, and Ravi, who failed. Next year: 9 A (50), 10 A (60).

    @BeforeEach
    void oneClass() {

        when(details.getClassId()).thenReturn(5L);
        when(details.getClassName()).thenReturn("Class 9");
        when(details.getSectionName()).thenReturn("A");
        when(details.getClassTeacherId()).thenReturn(CLASS_TEACHER.userId());
        when(details.getYearStatus()).thenReturn(AcademicYearStatus.CURRENT);
        when(details.getNextYearId()).thenReturn(2L);
        when(details.getNextYearStatus()).thenReturn(AcademicYearStatus.UPCOMING);
        when(details.getStudentsEnabled()).thenReturn(1);
        when(details.getExamId()).thenReturn(3L);
        when(promotions.findClass(1L, 5L)).thenReturn(Optional.of(details));
        when(promotions.lockStudents(5L, 2L, false)).thenReturn(List.of(asha, ravi));

        List<NextClassProjection> classes = List.of(nextClass(50L, "Class 9"), nextClass(60L, "Class 10"));
        when(promotions.findNextClasses(2L)).thenReturn(classes);

        List<ExamResultProjection> results = List.of(result(101L, "40"), result(102L, "10"));
        when(marks.findResults(3L, 5L, null)).thenReturn(results);
    }

    @Test
    void aStudentWhoFailedIsNeverPromotedByTheSystem() {
        PromotionResponse answer = send(null);
        assertEquals(1, answer.promoted());
        assertEquals(1, answer.withoutDecision());
        verify(promotions).saveDecisions(eq(5L), contains("{\"studentId\":102,\"decision\":null"));
        verify(promotions, never()).addToNextYear(any(), any(), any());
    }

    @Test
    void theClassTeacherCannotDecideWhoRepeatsOrLetAFailedStudentPass() {
        assertStatus(400, () -> send(List.of(decide(101L, PromotionDecision.REPEAT))));
        assertStatus(400, () -> send(List.of(decide(102L, PromotionDecision.PROMOTE))));
        assertStatus(400, () -> send(List.of(decide(102L, PromotionDecision.PASSED_OUT))));
        verify(promotions, never()).saveDecisions(any(), any());
        assertEquals(1, send(List.of(decide(102L, PromotionDecision.LEFT))).left());
    }

    @Test
    void onlyTheClassTeacherSends() {
        PromotionRequest request = new PromotionRequest(60L, false, null);
        assertStatus(403, () -> service.request(1L, 5L, SOMEBODY, request));
        assertStatus(403, () -> service.request(1L, 5L, SUPER_ADMIN, request));
        when(details.getYearStatus()).thenReturn(AcademicYearStatus.ARCHIVED);
        assertStatus(403, () -> service.request(1L, 5L, CLASS_TEACHER, request));
    }

    @Test
    void theSameClassInTheNextYearIsNoPromotion() {
        assertStatus(400, () -> service.request(
                1L, 5L, CLASS_TEACHER, new PromotionRequest(50L, false, null)));
    }

    @Test
    void everyStudentNeedsADecisionBeforeTheApproval() {
        requested();
        assertStatus(409, () -> approve(SENT_AT, null));
        verify(promotions, never()).saveOutcome(any(), any(), any(), any());

        when(promotions.addToNextYear(5L, 2L, 9L)).thenReturn(2);
        PromotionResponse answer = approve(SENT_AT, List.of(decide(102L, PromotionDecision.REPEAT)));
        assertEquals(1, answer.promoted());
        assertEquals(1, answer.repeated());
        verify(promotions).saveDecisions(eq(5L),
                contains("{\"studentId\":102,\"decision\":\"REPEAT\",\"nextClassId\":50}"));
        verify(promotions).saveOutcome(5L, "APPROVED", null, 9L);
        verify(promotions, never()).closeStudents(any(), any());
    }

    @Test
    void aRequestThatChangedInTheMeantimeIsNotApproved() {
        requested();
        List<PromotionDecisionRequest> decisions = List.of(decide(102L, PromotionDecision.LEFT));
        assertStatus(409, () -> approve(SENT_AT.minusSeconds(1), decisions));
        assertStatus(409, () -> approve(null, decisions));

        // Fewer rows than students: somebody changed the new class at the same moment
        when(promotions.addToNextYear(5L, 2L, 9L)).thenReturn(0);
        assertStatus(409, () -> approve(SENT_AT, decisions));
        verify(promotions, never()).saveOutcome(any(), any(), any(), any());
    }

    @Test
    void aClassIsPromotedOnceAndOnlyIntoAnOpenYear() {
        when(details.getPromotionStatus()).thenReturn(PromotionStatus.APPROVED);
        assertStatus(409, () -> approve(null, null));
        when(details.getPromotionStatus()).thenReturn(null);
        when(details.getNextYearStatus()).thenReturn(AcademicYearStatus.ARCHIVED);
        assertStatus(409, () -> approve(null, null));
        when(details.getNextYearId()).thenReturn(null);
        assertStatus(409, () -> approve(null, null));
        verify(promotions, never()).lockStudents(any(), any(), eq(true));
    }


    // HELPERS

    private void requested() {
        when(details.getPromotionStatus()).thenReturn(PromotionStatus.REQUESTED);
        when(details.getRequestedAt()).thenReturn(SENT_AT);
        when(asha.getDecision()).thenReturn(PromotionDecision.PROMOTE);
        when(asha.getNextClassId()).thenReturn(60L);
    }

    private PromotionResponse send(List<PromotionDecisionRequest> exceptions) {
        return service.request(1L, 5L, CLASS_TEACHER, new PromotionRequest(60L, false, exceptions));
    }

    private PromotionResponse approve(LocalDateTime sentAt, List<PromotionDecisionRequest> decisions) {
        return service.approve(1L, 5L, SUPER_ADMIN,
                new ApprovePromotionRequest(sentAt, null, false, decisions));
    }

    private static PromotionDecisionRequest decide(Long studentId, PromotionDecision decision) {
        return new PromotionDecisionRequest(studentId, decision, null);
    }

    private static PromotionStudentProjection student(Long id, String name) {
        PromotionStudentProjection row = mock(PromotionStudentProjection.class);
        when(row.getStudentId()).thenReturn(id);
        when(row.getFirstName()).thenReturn(name);
        when(row.getNextClassId()).thenReturn(null);
        when(row.getNewClassId()).thenReturn(null);
        return row;
    }

    private static NextClassProjection nextClass(Long id, String name) {
        NextClassProjection row = mock(NextClassProjection.class);
        when(row.getClassId()).thenReturn(id);
        when(row.getClassName()).thenReturn(name);
        when(row.getSectionName()).thenReturn("A");
        return row;
    }

    private static ExamResultProjection result(Long studentId, String theory) {
        ExamResultProjection row = mock(ExamResultProjection.class);
        when(row.getStudentId()).thenReturn(studentId);
        when(row.getTheoryMarks()).thenReturn(new BigDecimal(theory));
        when(row.getTheoryMaxMarks()).thenReturn(new BigDecimal("50"));
        when(row.getTheoryPassingMarks()).thenReturn(new BigDecimal("18"));
        when(row.getPracticalMarks()).thenReturn(null);
        when(row.getPracticalMaxMarks()).thenReturn(null);
        when(row.getPracticalPassingMarks()).thenReturn(null);
        return row;
    }

    private static void assertStatus(int status, Executable call) {
        assertEquals(status, assertThrows(ResponseStatusException.class, call).getStatusCode().value());
    }
}
