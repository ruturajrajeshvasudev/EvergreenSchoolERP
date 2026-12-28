package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.dto.GuardianRequest;
import com.example.evergreenschool.dto.StudentAcademicMappingRequest;
import com.example.evergreenschool.dto.StudentDetailsResponse;
import com.example.evergreenschool.dto.StudentRegistrationRequest;
import com.example.evergreenschool.dto.StudentRegistrationResponse;
import com.example.evergreenschool.dto.StudentSummaryResponse;
import com.example.evergreenschool.dto.StudentUpdateRequest;
import com.example.evergreenschool.entity.Student;
import com.example.evergreenschool.repository.StudentAcademicMappingRepository;
import com.example.evergreenschool.repository.StudentGuardianRepository;
import com.example.evergreenschool.repository.StudentRepository;
import com.example.evergreenschool.repository.projection.PlacementStateProjection;
import com.example.evergreenschool.repository.projection.StudentDetailsProjection;
import com.example.evergreenschool.repository.projection.StudentSummaryProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.StudentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class StudentServiceImpl implements StudentService {

    private static final String DUPLICATE_ADMISSION_NUMBER =
            "This school already has a student with this admission number.";

    private static final String DUPLICATE_ROLL_NUMBER =
            "This roll number is already used in this class.";

    // SQL does not allow an empty IN list, and no guardian has ID 0
    private static final List<Long> NO_IDS = List.of(0L);

    private final StudentRepository studentRepository;
    private final StudentGuardianRepository guardianRepository;
    private final StudentAcademicMappingRepository mappingRepository;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // REGISTER: student, guardians and class, all or nothing

    @Override
    @Transactional
    public StudentRegistrationResponse registerStudent(
            Long schoolId, StudentRegistrationRequest request, AuthenticatedUser actor) {


        Student student = insertStudent(schoolId, request, actor.userId());

        guardianRepository.addNew(
                student.getId(), toJson(request.guardians(), false), actor.userId());

        addToAcademicYear(schoolId, student.getId(), request.academicMapping(), actor.userId());

        log.info("Student registered. studentId={}, schoolId={}, by={}",
                student.getId(), schoolId, actor.userId());

        return new StudentRegistrationResponse(
                student.getId(),
                student.getAdmissionNumber(),
                "Student registered successfully."
        );
    }

    private Student insertStudent(
            Long schoolId, StudentRegistrationRequest request, Long userId) {

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        Student student = new Student();
        student.setSchoolId(schoolId);
        student.setAdmissionNumber(AcademicErrors.clean(request.admissionNumber()));
        student.setAdmissionDate(request.admissionDate());
        student.setFirstName(AcademicErrors.clean(request.firstName()));
        student.setMiddleName(AcademicErrors.cleanToNull(request.middleName()));
        student.setLastName(AcademicErrors.cleanToNull(request.lastName()));
        student.setGender(request.gender());
        student.setDateOfBirth(request.dateOfBirth());
        student.setBloodGroup(request.bloodGroup());
        student.setMobile(AcademicErrors.cleanToNull(request.mobile()));
        student.setEmail(AcademicErrors.cleanToNull(request.email()));
        student.setAddress(trimToNull(request.address()));
        student.setPreviousSchoolName(AcademicErrors.cleanToNull(request.previousSchoolName()));
        student.setCreatedBy(userId);
        student.setCreatedAt(now);
        student.setModifiedBy(userId);
        student.setUpdatedAt(now);

        try {
            return studentRepository.saveAndFlush(student);
        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE_ADMISSION_NUMBER);
        }
    }


    // GET BY ID

    @Override
    public StudentDetailsResponse getStudent(Long schoolId, Long studentId) {

        List<StudentDetailsProjection> rows =
                studentRepository.findDetails(studentId, schoolId);

        if (rows.isEmpty()) {
            throw studentNotFound();
        }

        return StudentDetailsResponse.from(rows, guardianRepository.findActive(studentId));
    }


    // GET ALL OF A SCHOOL

    @Override
    public Page<StudentSummaryResponse> getStudents(
            Long schoolId, Long yearId, Long classId,
            StudentStatus status, String search, Pageable pageable) {

        Page<StudentSummaryProjection> students = studentRepository.findStudents(
                schoolId, yearId, classId,
                status == null ? null : status.name(), toLikePattern(search), pageable);


        return students.map(StudentSummaryResponse::from);
    }


    // UPDATE

    // READ_COMMITTED: with MySQL's default, two updates that both replace guardians
    // can lock each other out, and one of them fails

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateStudent(
            Long schoolId, Long studentId, StudentUpdateRequest request, AuthenticatedUser actor) {

        updateDetails(schoolId, studentId, request, actor.userId());

        if (request.guardians() != null) {
            updateGuardians(studentId, request.guardians(), actor.userId());
        }

        if (request.academicMapping() != null) {
            updateAcademicYear(schoolId, studentId, request.academicMapping(), actor.userId());
        }

        log.info("Student updated. studentId={}, schoolId={}, guardians={}, class={}, by={}",
                studentId, schoolId, request.guardians() != null,
                request.academicMapping() != null, actor.userId());
    }

    private void updateDetails(
            Long schoolId, Long studentId, StudentUpdateRequest request, Long userId) {

        try {

            int updated = studentRepository.updateDetails(
                    studentId,
                    schoolId,
                    AcademicErrors.clean(request.admissionNumber()),
                    request.admissionDate(),
                    AcademicErrors.clean(request.firstName()),
                    AcademicErrors.cleanToNull(request.middleName()),
                    AcademicErrors.cleanToNull(request.lastName()),
                    request.gender().name(),
                    request.dateOfBirth(),
                    request.bloodGroup() == null ? null : request.bloodGroup().name(),
                    AcademicErrors.cleanToNull(request.mobile()),
                    AcademicErrors.cleanToNull(request.email()),
                    trimToNull(request.address()),
                    AcademicErrors.cleanToNull(request.previousSchoolName()),
                    userId
            );

            if (updated == 0) {
                throw studentNotFound();
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE_ADMISSION_NUMBER);
        }
    }

    private void updateGuardians(Long studentId, List<GuardianRequest> guardians, Long userId) {

        List<Long> ids = guardians.stream()
                .map(GuardianRequest::id)
                .filter(Objects::nonNull)
                .toList();

        String json = toJson(guardians, true);

        guardianRepository.deactivateOthers(studentId, ids.isEmpty() ? NO_IDS : ids, userId);

        if (!ids.isEmpty()
                && guardianRepository.updateExisting(studentId, json, userId) != ids.size()) {

            log.warn("Unknown guardian in an update. studentId={}, by={}", studentId, userId);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "One or more guardians do not belong to this student or were removed.");
        }

        if (ids.size() < guardians.size()) {
            guardianRepository.addNew(studentId, json, userId);
        }
    }


    // STATUS

    @Override
    @Transactional
    public void updateStatus(
            Long schoolId, Long studentId, StudentStatus status, AuthenticatedUser actor) {

        if (studentRepository.updateStatus(
                studentId, schoolId, status.name(), actor.userId()) == 0) {
            throw studentNotFound();
        }

        log.info("Student status changed. studentId={}, schoolId={}, status={}, by={}",
                studentId, schoolId, status, actor.userId());
    }


    // CLASS IN AN ACADEMIC YEAR

    private void updateAcademicYear(
            Long schoolId, Long studentId, StudentAcademicMappingRequest request, Long userId) {

        int updated;

        try {
            updated = mappingRepository.update(
                    schoolId, studentId, request.academicYearId(), request.classId(),
                    AcademicErrors.cleanToNull(request.rollNumber()), userId);
        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE_ROLL_NUMBER);
        }

        // Not in this year yet, or not allowed. Adding finds out which.
        if (updated == 0) {
            addToAcademicYear(schoolId, studentId, request, userId);
        }
    }

    private void addToAcademicYear(
            Long schoolId, Long studentId, StudentAcademicMappingRequest request, Long userId) {

        try {

            int created = mappingRepository.create(
                    schoolId, studentId, request.academicYearId(), request.classId(),
                    AcademicErrors.cleanToNull(request.rollNumber()), userId);

            if (created == 0) {
                throw placementRefused(schoolId, request);
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE_ROLL_NUMBER);
        }
    }

    private ResponseStatusException placementRefused(
            Long schoolId, StudentAcademicMappingRequest request) {

        return mappingRepository.findPlacementState(
                        schoolId, request.academicYearId(), request.classId())
                .map(this::explain)
                .orElseGet(() -> errors.notFound("The academic year was not found."));
    }

    private ResponseStatusException explain(PlacementStateProjection state) {

        if (AcademicErrors.isArchived(state.getYearStatus())) {
            return errors.archived();
        }

        if (state.getClassStatus() == null) {
            return errors.notFound("The class was not found in this academic year.");
        }

        return errors.conflict("This class is inactive.");
    }


    // HELPERS

    // The list that StudentGuardianRepository reads. IDs mean nothing for a new student.

    private String toJson(List<GuardianRequest> guardians, boolean withIds) {

        return jsonMapper.writeValueAsString(guardians.stream()
                .map(guardian -> new GuardianRequest(
                        withIds ? guardian.id() : null,
                        AcademicErrors.clean(guardian.guardianName()),
                        guardian.relationship(),
                        AcademicErrors.clean(guardian.mobile()),
                        AcademicErrors.cleanToNull(guardian.email()),
                        AcademicErrors.cleanToNull(guardian.occupation()),
                        guardian.isPrimaryContact()
                ))
                .toList());
    }

    // "%", "_" and the escape character "!" are searched as normal characters

    static String toLikePattern(String search) {

        String text = AcademicErrors.cleanToNull(search);

        return text == null ? null : "%" + text
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_") + "%";
    }

    // Keeps the line breaks of an address

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private ResponseStatusException studentNotFound() {
        return errors.notFound("The student was not found.");
    }
}
