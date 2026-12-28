package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.GuardianRelationship;
import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.dto.GuardianRequest;
import com.example.evergreenschool.dto.StudentAcademicMappingRequest;
import com.example.evergreenschool.dto.StudentRegistrationRequest;
import com.example.evergreenschool.dto.StudentUpdateRequest;
import com.example.evergreenschool.entity.Student;
import com.example.evergreenschool.repository.AcademicYearRepository;
import com.example.evergreenschool.repository.StudentAcademicMappingRepository;
import com.example.evergreenschool.repository.StudentGuardianRepository;
import com.example.evergreenschool.repository.StudentRepository;
import com.example.evergreenschool.repository.projection.PlacementStateProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Unstubbed repository calls answer 0 or empty: nothing was saved or found

class StudentServiceImplTest {

    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(9L, "admin", 1L, false);

    private static final StudentAcademicMappingRequest CLASS_5A =
            new StudentAcademicMappingRequest(3L, 5L, " 12 ");

    private final StudentRepository students = mock(StudentRepository.class);
    private final StudentGuardianRepository guardians = mock(StudentGuardianRepository.class);
    private final StudentAcademicMappingRepository mappings = mock(StudentAcademicMappingRepository.class);

    private final StudentServiceImpl service = new StudentServiceImpl(
            students, guardians, mappings,
            new AcademicErrors(mock(AcademicYearRepository.class)),
            JsonMapper.builder().build());

    @BeforeEach
    void savedStudentGetsAnId() {
        when(students.saveAndFlush(any())).thenAnswer(call -> {
            Student student = call.getArgument(0);
            assertEquals(StudentStatus.ACTIVE, student.getStatus());
            assertEquals("Asha", student.getFirstName());
            assertEquals(1L, student.getSchoolId());
            student.setId(50L);
            return student;
        });
    }

    @Test
    void registrationSavesAllThreeWithoutAnyExtraQuery() {
        when(mappings.create(1L, 50L, 3L, 5L, "12", 9L)).thenReturn(1);

        assertEquals(50L, service.registerStudent(1L, registration(), ADMIN).id());

        // The ID that was sent for a new student is ignored
        verify(guardians).addNew(eq(50L), eq("[{\"id\":null,\"guardianName\":\"Suresh Patil\","
                + "\"relationship\":\"FATHER\",\"mobile\":\"9876543210\",\"email\":null,"
                + "\"occupation\":null,\"isPrimaryContact\":true}]"), eq(9L));
    }

    @Test
    void refusedClassIsExplained() {
        Executable register = () -> service.registerStudent(1L, registration(), ADMIN);

        assertEquals("The academic year was not found.", assertStatus(404, register));
        assertEquals("This academic year is archived and cannot be changed.", refused(
                409, register, AcademicYearStatus.ARCHIVED, null));
        assertEquals("The class was not found in this academic year.", refused(
                404, register, AcademicYearStatus.CURRENT, null));
        assertEquals("This class is inactive.", refused(
                409, register, AcademicYearStatus.CURRENT, AcademicRecordStatus.INACTIVE));
    }

    @Test
    void duplicatesAreNamed() {
        var duplicate = new DataIntegrityViolationException("x", new SQLException("x", "23000", 1062));
        Executable register = () -> service.registerStudent(1L, registration(), ADMIN);

        when(mappings.create(1L, 50L, 3L, 5L, "12", 9L)).thenThrow(duplicate);
        assertEquals("This roll number is already used in this class.", assertStatus(409, register));

        doThrow(duplicate).when(students).saveAndFlush(any());
        assertEquals("This school already has a student with this admission number.",
                assertStatus(409, register));
    }

    @Test
    void updateOfAnUnknownStudentTouchesNothingElse() {
        assertEquals("The student was not found.",
                assertStatus(404, () -> service.updateStudent(1L, 50L, update(4L), ADMIN)));
        verifyNoInteractions(guardians, mappings);
    }

    @Test
    void guardianOfAnotherStudentIsRefused() {
        when(students.updateDetails(eq(50L), eq(1L), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), eq(9L))).thenReturn(1);

        assertStatus(400, () -> service.updateStudent(1L, 50L, update(4L), ADMIN));

        when(guardians.updateExisting(anyLong(), anyString(), anyLong())).thenReturn(1);
        service.updateStudent(1L, 50L, update(4L), ADMIN);
        verify(guardians, never()).addNew(anyLong(), anyString(), anyLong());
    }


    private String refused(
            int status, Executable action, AcademicYearStatus year,
            AcademicRecordStatus schoolClass) {

        PlacementStateProjection state = mock(PlacementStateProjection.class);
        when(state.getYearStatus()).thenReturn(year);
        when(state.getClassStatus()).thenReturn(schoolClass);
        when(mappings.findPlacementState(1L, 3L, 5L)).thenReturn(Optional.of(state));

        return assertStatus(status, action);
    }

    private static String assertStatus(int status, Executable action) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, action);
        assertEquals(status, error.getStatusCode().value());
        return error.getReason();
    }

    private static List<GuardianRequest> father(Long id) {
        return List.of(new GuardianRequest(id, " Suresh  Patil ", GuardianRelationship.FATHER,
                "9876543210", " ", null, true));
    }

    private static StudentRegistrationRequest registration() {
        return new StudentRegistrationRequest("ADM-1", LocalDate.of(2026, 4, 1), " Asha ", null, null,
                Gender.FEMALE, LocalDate.of(2015, 6, 12), null, null, null, null, null,
                father(99L), CLASS_5A);
    }

    private static StudentUpdateRequest update(Long guardianId) {
        return new StudentUpdateRequest("ADM-1", LocalDate.of(2026, 4, 1), "Asha", null, null,
                Gender.FEMALE, LocalDate.of(2015, 6, 12), null, null, null, null, null,
                father(guardianId), null);
    }
}
