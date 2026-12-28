package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.dto.CreateClassRequest;
import com.example.evergreenschool.dto.SchoolClassResponse;
import com.example.evergreenschool.dto.TeacherResponse;
import com.example.evergreenschool.dto.UpdateClassRequest;
import com.example.evergreenschool.repository.SchoolClassRepository;
import com.example.evergreenschool.repository.projection.SchoolClassProjection;
import com.example.evergreenschool.service.SchoolClassService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolClassServiceImpl implements SchoolClassService {

    private static final String DUPLICATE =
            "This academic year already has this class and section. It may be inactive.";

    private static final String MIXED_SECTIONS =
            "A class has either one row without a section, or a section name in every row. "
                    + "Please check the other rows of this class.";

    private final SchoolClassRepository repository;
    private final TimetableClashes timetableClashes;
    private final AcademicErrors errors;


    // LIST

    @Override
    public List<SchoolClassResponse> getClasses(Long schoolId, Long yearId) {

        List<SchoolClassProjection> rows = repository.findByYear(schoolId, yearId);

        if (rows.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        return rows.stream()
                .filter(row -> row.getId() != null)
                .map(row -> new SchoolClassResponse(
                        row.getId(),
                        row.getAcademicYearId(),
                        row.getClassName(),
                        row.getSectionName(),
                        row.getRoom(),
                        row.getDisplayOrder(),
                        row.getSectionCapacity(),
                        row.getStatus(),
                        row.getTeacherId() == null ? null : new TeacherResponse(
                                row.getTeacherId(),
                                row.getEmployeeCode(),
                                row.getFirstName(),
                                row.getLastName(),
                                row.getTeacherStatus() == UserStatus.ACTIVE
                        )
                ))
                .toList();
    }


    // CREATE

    // READ_COMMITTED: with MySQL's default, two sections of a class that are saved at
    // the same moment can lock each other out, and one of them fails

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void createClass(
            Long schoolId, Long userId, CreateClassRequest request) {

        try {

            int created = repository.createClass(
                    schoolId,
                    request.academicYearId(),
                    AcademicErrors.clean(request.className()),
                    AcademicErrors.cleanToNull(request.sectionName()),
                    AcademicErrors.cleanToNull(request.room()),
                    request.displayOrder(),
                    request.sectionCapacity(),
                    request.classTeacherId(),
                    userId
            );

            if (created == 0) {
                throw createRefused(schoolId, request);
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE);
        }

        log.info("Class created. schoolId={}, classTeacherId={}, by={}",
                schoolId, request.classTeacherId(), userId);
    }


    // UPDATE. Another room must also fit the timetable.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateClass(
            Long schoolId, Long userId, Long classId, UpdateClassRequest request) {

        boolean hasTimings = !timetableClashes.lockPeriods(schoolId, classId).isEmpty();

        try {

            int updated = repository.updateClass(
                    schoolId,
                    classId,
                    AcademicErrors.clean(request.className()),
                    AcademicErrors.cleanToNull(request.sectionName()),
                    AcademicErrors.cleanToNull(request.room()),
                    request.displayOrder(),
                    request.sectionCapacity(),
                    request.classTeacherId(),
                    request.status().name(),
                    userId
            );

            if (updated == 0) {
                throw updateRefused(schoolId, classId, request.classTeacherId());
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE);
        }

        if (hasTimings && request.status() == AcademicRecordStatus.ACTIVE) {
            timetableClashes.refuseClashes(classId);
        }

        log.info("Class updated. classId={}, status={}, classTeacherId={}, by={}",
                classId, request.status(), request.classTeacherId(), userId);
    }


    // SET ONLY THE CLASS TEACHER

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void assignClassTeacher(
            Long schoolId, Long userId, Long classId, Long teacherId) {

        if (repository.assignClassTeacher(schoolId, classId, teacherId, userId) == 0) {
            throw assignRefused(schoolId, classId);
        }

        log.info("Class teacher added. classId={}, classTeacherId={}, by={}",
                classId, teacherId, userId);
    }

    private ResponseStatusException assignRefused(Long schoolId, Long classId) {

        return repository.findStates(schoolId, List.of(classId)).stream()
                .findFirst()
                .map(state -> {

                    if (AcademicErrors.isArchived(state.getYearStatus())) {
                        return errors.archived();
                    }

                    return state.getClassStatus() == AcademicRecordStatus.INACTIVE
                            ? errors.conflict("This class is inactive.")
                            : errors.teacherNotFound();
                })
                .orElseGet(() -> errors.notFound("The class was not found."));
    }


    private ResponseStatusException createRefused(Long schoolId, CreateClassRequest request) {

        ResponseStatusException reason =
                errors.yearRefused(schoolId, request.academicYearId(), MIXED_SECTIONS);

        // A missing or archived year comes first
        return MIXED_SECTIONS.equals(reason.getReason())
                && isTeacherRefused(schoolId, request.classTeacherId(), null)
                ? errors.teacherNotFound()
                : reason;
    }

    private ResponseStatusException updateRefused(
            Long schoolId, Long classId, Long classTeacherId) {

        return repository.findStates(schoolId, List.of(classId)).stream()
                .findFirst()
                .map(state -> {

                    if (AcademicErrors.isArchived(state.getYearStatus())) {
                        return errors.archived();
                    }

                    return isTeacherRefused(schoolId, classTeacherId, classId)
                            ? errors.teacherNotFound()
                            : errors.conflict(MIXED_SECTIONS);
                })
                .orElseGet(() -> errors.notFound("The class was not found."));
    }

    private boolean isTeacherRefused(Long schoolId, Long teacherId, Long classId) {
        return teacherId != null
                && repository.countSelectableTeacher(schoolId, teacherId, classId) == 0;
    }
}
