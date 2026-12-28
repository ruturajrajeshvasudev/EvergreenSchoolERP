package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.dto.CreateSubjectRequest;
import com.example.evergreenschool.dto.SubjectResponse;
import com.example.evergreenschool.dto.TeacherOptionResponse;
import com.example.evergreenschool.dto.TeacherResponse;
import com.example.evergreenschool.dto.UpdateSubjectRequest;
import com.example.evergreenschool.repository.SchoolClassRepository;
import com.example.evergreenschool.repository.SubjectRepository;
import com.example.evergreenschool.repository.TimetableSlotRepository;
import com.example.evergreenschool.repository.projection.AcademicStateProjection;
import com.example.evergreenschool.repository.projection.SubjectProjection;
import com.example.evergreenschool.repository.projection.TeacherOptionProjection;
import com.example.evergreenschool.service.SubjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

@Slf4j
@Service
@RequiredArgsConstructor
public class SubjectServiceImpl implements SubjectService {

    private static final String DUPLICATE =
            "One of the classes already has a subject with this code. It may be inactive.";

    private final SubjectRepository repository;
    private final SchoolClassRepository classRepository;
    private final TimetableSlotRepository slotRepository;
    private final TimetableClashes timetableClashes;
    private final AcademicErrors errors;


    // LIST

    @Override
    public List<SubjectResponse> getSubjects(Long schoolId, Long yearId) {

        List<SubjectProjection> rows = repository.findByYear(schoolId, yearId);

        if (rows.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        return rows.stream()
                .filter(row -> row.getId() != null)
                .map(SubjectServiceImpl::toResponse)
                .toList();
    }

    @Override
    public List<SubjectResponse> getMySubjects(Long schoolId, Long userId) {

        return repository.findByTeacher(schoolId, userId).stream()
                .map(SubjectServiceImpl::toResponse)
                .toList();
    }

    @Override
    public List<SubjectResponse> getSubjectsOfTeacher(Long schoolId, Long teacherId) {

        List<SubjectProjection> rows = repository.findByTeacherId(schoolId, teacherId);

        if (rows.isEmpty()) {
            throw errors.notFound("The teacher was not found.");
        }

        return rows.stream()
                .filter(row -> row.getId() != null)
                .map(SubjectServiceImpl::toResponse)
                .toList();
    }

    private static SubjectResponse toResponse(SubjectProjection row) {

        return new SubjectResponse(
                row.getId(),
                row.getClassId(),
                row.getClassName(),
                row.getSectionName(),
                row.getSubjectName(),
                row.getSubjectCode(),
                row.getDepartment(),
                row.getStatus(),
                row.getTeacherId() == null ? null : new TeacherResponse(
                        row.getTeacherId(),
                        row.getEmployeeCode(),
                        row.getFirstName(),
                        row.getLastName(),
                        row.getTeacherStatus() == UserStatus.ACTIVE
                )
        );
    }


    // TEACHER DROPDOWN

    @Override
    public List<TeacherOptionResponse> getTeachers(Long schoolId) {

        List<TeacherOptionProjection> teachers = repository.findTeachers(schoolId);


        return teachers.stream()
                .map(teacher -> new TeacherOptionResponse(
                        teacher.getId(),
                        teacher.getEmployeeCode(),
                        teacher.getFirstName(),
                        teacher.getLastName(),
                        teacher.getDepartment()
                ))
                .toList();
    }


    // CREATE: the same subject for one or more classes, all or nothing

    // READ_COMMITTED: with MySQL's default, two requests at the same moment can lock
    // each other out, and one of them fails

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void createSubject(
            Long schoolId, Long userId, CreateSubjectRequest request) {

        Set<Long> classIds = new TreeSet<>(request.classIds());

        try {

            int created = repository.createForClasses(
                    schoolId,
                    classIds,
                    AcademicErrors.clean(request.subjectName()),
                    AcademicErrors.clean(request.subjectCode()),
                    AcademicErrors.cleanToNull(request.department()),
                    request.teacherId(),
                    userId
            );

            if (created < classIds.size()) {
                throw createRefused(schoolId, classIds);
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE);
        }

        log.info("Subject created. schoolId={}, classes={}, teacherId={}, by={}",
                schoolId, classIds, request.teacherId(), userId);
    }

    private ResponseStatusException createRefused(Long schoolId, Set<Long> classIds) {

        List<AcademicStateProjection> classes = classRepository.findStates(schoolId, classIds);

        if (classes.size() < classIds.size()) {
            return errors.notFound("One or more classes were not found.");
        }

        if (classes.stream().anyMatch(row -> AcademicErrors.isArchived(row.getYearStatus()))) {
            return errors.archived();
        }

        return classes.stream().anyMatch(SubjectServiceImpl::isClassInactive)
                ? errors.conflict("One or more classes are inactive.")
                : errors.teacherNotFound();
    }


    // UPDATE. A subject never moves to another class. Another teacher must also fit the
    // timetable, and an inactive subject leaves it.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateSubject(
            Long schoolId, Long userId, Long subjectId, UpdateSubjectRequest request) {

        Optional<Long> classId = timetableClashes.lockClassOfSubject(schoolId, subjectId);

        try {

            int updated = repository.updateSubject(
                    schoolId,
                    subjectId,
                    AcademicErrors.clean(request.subjectName()),
                    AcademicErrors.clean(request.subjectCode()),
                    AcademicErrors.cleanToNull(request.department()),
                    request.teacherId(),
                    request.status().name(),
                    userId
            );

            if (updated == 0) {
                throw updateRefused(schoolId, subjectId, request.status());
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE);
        }

        if (classId.isPresent()) {
            if (request.status() == AcademicRecordStatus.INACTIVE) {
                slotRepository.deleteSlotsOfSubject(subjectId);
            } else {
                timetableClashes.refuseClashes(classId.get());
            }
        }

        log.info("Subject updated. subjectId={}, status={}, teacherId={}, by={}",
                subjectId, request.status(), request.teacherId(), userId);
    }

    private ResponseStatusException updateRefused(
            Long schoolId, Long subjectId, AcademicRecordStatus status) {

        return repository.findState(schoolId, subjectId)
                .map(state -> {

                    if (AcademicErrors.isArchived(state.getYearStatus())) {
                        return errors.archived();
                    }

                    return status == AcademicRecordStatus.ACTIVE && isClassInactive(state)
                            ? errors.conflict("The class of this subject is inactive.")
                            : errors.teacherNotFound();
                })
                .orElseGet(() -> errors.notFound("The subject was not found."));
    }


    // SET ONLY THE TEACHER

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void assignTeacher(
            Long schoolId, Long userId, Long subjectId, Long teacherId) {

        Optional<Long> classId = timetableClashes.lockClassOfSubject(schoolId, subjectId);

        if (repository.assignTeacher(schoolId, subjectId, teacherId, userId) == 0) {
            throw assignRefused(schoolId, subjectId, teacherId);
        }

        classId.ifPresent(timetableClashes::refuseClashes);

        log.info("Teacher added to subject. subjectId={}, teacherId={}, by={}",
                subjectId, teacherId, userId);
    }

    private ResponseStatusException assignRefused(
            Long schoolId, Long subjectId, Long teacherId) {

        return repository.findState(schoolId, subjectId)
                .map(state -> {

                    if (AcademicErrors.isArchived(state.getYearStatus())) {
                        return errors.archived();
                    }

                    return classRepository.countSelectableTeacher(schoolId, teacherId, null) == 0
                            ? errors.teacherNotFound()
                            : errors.conflict("This subject or its class is inactive.");
                })
                .orElseGet(() -> errors.notFound("The subject was not found."));
    }


    // HELPERS

    private static boolean isClassInactive(AcademicStateProjection state) {
        return state.getClassStatus() == AcademicRecordStatus.INACTIVE;
    }
}
