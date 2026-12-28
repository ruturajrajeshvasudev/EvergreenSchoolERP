package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.dto.CreateClassRequest;
import com.example.evergreenschool.dto.CreateSubjectRequest;
import com.example.evergreenschool.dto.UpdateClassRequest;
import com.example.evergreenschool.dto.UpdateSubjectRequest;
import com.example.evergreenschool.repository.AcademicYearRepository;
import com.example.evergreenschool.repository.SubjectRepository;
import com.example.evergreenschool.repository.SchoolClassRepository;
import com.example.evergreenschool.repository.TimetablePeriodRepository;
import com.example.evergreenschool.repository.TimetableSlotRepository;
import com.example.evergreenschool.repository.projection.AcademicStateProjection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Unstubbed repository calls answer 0 or empty: nothing was saved or found

class AcademicServicesTest {

    private static final CreateClassRequest NEW_CLASS =
            new CreateClassRequest(3L, "  Class   5 ", " A ", "", 5, 40, 21L);

    private static final UpdateClassRequest NO_SECTION =
            new UpdateClassRequest("Class 5", null, null, 5, 40, 21L, AcademicRecordStatus.ACTIVE);

    private static final CreateSubjectRequest MATHS =
            new CreateSubjectRequest(List.of(8L, 7L, 8L), " Maths ", "M-1", " ", 21L);

    private final AcademicYearRepository years = mock(AcademicYearRepository.class);
    private final SchoolClassRepository classes = mock(SchoolClassRepository.class);
    private final SubjectRepository subjects = mock(SubjectRepository.class);

    private final AcademicErrors errors = new AcademicErrors(years);
    private final TimetableSlotRepository slots = mock(TimetableSlotRepository.class);
    private final TimetableClashes clashes =
            new TimetableClashes(mock(TimetablePeriodRepository.class), slots);
    private final SchoolClassServiceImpl classService =
            new SchoolClassServiceImpl(classes, clashes, errors);
    private final SubjectServiceImpl subjectService =
            new SubjectServiceImpl(subjects, classes, slots, clashes, errors);

    @Test
    void savesTheNameWithoutExtraSpacesAndNeedsNoSecondQuery() {
        when(classes.createClass(1L, 3L, "Class 5", "A", null, 5, 40, 21L, 9L)).thenReturn(1);
        classService.createClass(1L, 9L, NEW_CLASS);
        verifyNoInteractions(years);
    }

    @Test
    void classCannotBeAddedToAnArchivedOrUnknownYear() {
        assertStatus(404, () -> classService.createClass(1L, 9L, NEW_CLASS));
        when(years.findStatus(3L, 1L)).thenReturn(Optional.of("ARCHIVED"));
        assertEquals("This academic year is archived and cannot be changed.",
                assertStatus(409, () -> classService.createClass(1L, 9L, NEW_CLASS)).getReason());
        when(years.findStatus(3L, 1L)).thenReturn(Optional.of("CURRENT"));
        assertEquals("The teacher is not an active teaching staff member of this school.",
                assertStatus(404, () -> classService.createClass(1L, 9L, NEW_CLASS)).getReason());
        when(classes.countSelectableTeacher(1L, 21L, null)).thenReturn(1);
        assertTrue(assertStatus(409, () -> classService.createClass(1L, 9L, NEW_CLASS))
                .getReason().startsWith("A class has either one row without a section"));
    }

    @Test
    void onlyADuplicateIsReportedAsADuplicate() {
        var duplicate = new DataIntegrityViolationException("x", new SQLException("x", "23000", 1062));
        var other = new DataIntegrityViolationException("x", new SQLException("x", "23000", 1452));
        when(classes.createClass(1L, 3L, "Class 5", "A", null, 5, 40, 21L, 9L)).thenThrow(duplicate, other);

        assertStatus(409, () -> classService.createClass(1L, 9L, NEW_CLASS));
        assertSame(other, assertThrows(DataIntegrityViolationException.class,
                () -> classService.createClass(1L, 9L, NEW_CLASS)));
    }

    @Test
    void refusedClassUpdateIsExplained() {
        Executable update = () -> classService.updateClass(1L, 9L, 7L, NO_SECTION);
        assertStatus(404, update);

        AcademicStateProjection open = state(AcademicYearStatus.CURRENT);
        when(classes.findStates(1L, List.of(7L))).thenReturn(List.of(open));
        assertEquals("The teacher is not an active teaching staff member of this school.",
                assertStatus(404, update).getReason());
        when(classes.countSelectableTeacher(1L, 21L, 7L)).thenReturn(1);
        assertTrue(assertStatus(409, update)
                .getReason().startsWith("A class has either one row without a section"));

        AcademicStateProjection archived = state(AcademicYearStatus.ARCHIVED);
        when(classes.findStates(1L, List.of(7L))).thenReturn(List.of(archived));
        assertEquals("This academic year is archived and cannot be changed.",
                assertStatus(409, update).getReason());
    }

    @Test
    void aSubjectIsSavedForEveryClassOrNone() {
        when(subjects.createForClasses(1L, Set.of(7L, 8L), "Maths", "M-1", null, 21L, 9L)).thenReturn(2, 1);
        subjectService.createSubject(1L, 9L, MATHS);
        verifyNoInteractions(classes, years);

        List<AcademicStateProjection> one = List.of(state(AcademicYearStatus.CURRENT));
        List<AcademicStateProjection> both = List.of(one.getFirst(), one.getFirst());
        when(classes.findStates(1L, Set.of(7L, 8L))).thenReturn(one, both);
        assertEquals("One or more classes were not found.",
                assertStatus(404, () -> subjectService.createSubject(1L, 9L, MATHS)).getReason());
        assertEquals("The teacher is not an active teaching staff member of this school.",
                assertStatus(404, () -> subjectService.createSubject(1L, 9L, MATHS)).getReason());
    }

    @Test
    void refusedSubjectUpdateIsExplained() {
        Executable update = () -> subjectService.updateSubject(1L, 9L, 4L, new UpdateSubjectRequest(
                "Maths", "M-1", null, 21L, AcademicRecordStatus.ACTIVE));
        assertEquals("The subject was not found.", assertStatus(404, update).getReason());

        AcademicStateProjection archived = state(AcademicYearStatus.ARCHIVED);
        AcademicStateProjection open = state(AcademicYearStatus.CURRENT);
        when(subjects.findState(1L, 4L)).thenReturn(Optional.of(archived), Optional.of(open));
        assertStatus(409, update);
        assertEquals("The teacher is not an active teaching staff member of this school.",
                assertStatus(404, update).getReason());
    }

    @Test
    void refusedTeacherOfASubjectIsExplained() {
        Executable assign = () -> subjectService.assignTeacher(1L, 9L, 4L, 21L);
        assertEquals("The subject was not found.", assertStatus(404, assign).getReason());

        AcademicStateProjection archived = state(AcademicYearStatus.ARCHIVED);
        AcademicStateProjection open = state(AcademicYearStatus.CURRENT);
        when(subjects.findState(1L, 4L)).thenReturn(Optional.of(archived), Optional.of(open));
        assertStatus(409, assign);
        assertEquals("The teacher is not an active teaching staff member of this school.",
                assertStatus(404, assign).getReason());
        when(classes.countSelectableTeacher(1L, 21L, null)).thenReturn(1);
        assertEquals("This subject or its class is inactive.", assertStatus(409, assign).getReason());

        when(subjects.assignTeacher(1L, 4L, 21L, 9L)).thenReturn(1);
        subjectService.assignTeacher(1L, 9L, 4L, 21L);
    }

    @Test
    void refusedClassTeacherIsExplained() {
        Executable assign = () -> classService.assignClassTeacher(1L, 9L, 7L, 21L);
        assertEquals("The class was not found.", assertStatus(404, assign).getReason());

        AcademicStateProjection archived = state(AcademicYearStatus.ARCHIVED);
        AcademicStateProjection open = state(AcademicYearStatus.CURRENT);
        when(classes.findStates(1L, List.of(7L))).thenReturn(List.of(archived), List.of(open));
        assertStatus(409, assign);
        assertEquals("The teacher is not an active teaching staff member of this school.",
                assertStatus(404, assign).getReason());

        when(classes.assignClassTeacher(1L, 7L, 21L, 9L)).thenReturn(1);
        classService.assignClassTeacher(1L, 9L, 7L, 21L);
    }

    @Test
    void listSaysWhenThereIsNoCurrentYear() {
        when(classes.findByYear(1L, null)).thenReturn(List.of());
        assertEquals("No current academic year is set for this school.",
                assertStatus(404, () -> classService.getClasses(1L, null)).getReason());
    }

    private static ResponseStatusException assertStatus(int status, Executable action) {
        var exception = assertThrows(ResponseStatusException.class, action);
        assertEquals(status, exception.getStatusCode().value());
        return exception;
    }

    private static AcademicStateProjection state(AcademicYearStatus yearStatus) {
        return new AcademicStateProjection() {
            public AcademicYearStatus getYearStatus() { return yearStatus; }
            public AcademicRecordStatus getClassStatus() { return AcademicRecordStatus.ACTIVE; }
        };
    }
}
