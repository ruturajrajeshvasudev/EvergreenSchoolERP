package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamStatus;
import com.example.evergreenschool.dto.CreateExamRequest;
import com.example.evergreenschool.dto.CreateExamResponse;
import com.example.evergreenschool.dto.ExamProgressResponse;
import com.example.evergreenschool.dto.ExamSummaryResponse;
import com.example.evergreenschool.dto.UpdateExamRequest;
import com.example.evergreenschool.entity.Exam;
import com.example.evergreenschool.repository.ExamClassRepository;
import com.example.evergreenschool.repository.ExamRepository;
import com.example.evergreenschool.repository.projection.ExamClassProjection;
import com.example.evergreenschool.repository.projection.ExamListProjection;
import com.example.evergreenschool.repository.projection.ExamProgressProjection;
import com.example.evergreenschool.repository.projection.ExamYearProjection;
import com.example.evergreenschool.repository.projection.LockedExamProjection;
import com.example.evergreenschool.security.ExamActor;
import com.example.evergreenschool.service.ExamService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExamServiceImpl implements ExamService {

    private static final String DUPLICATE =
            "An exam with this name already exists in this academic year.";

    // An exam period is never longer. Catches a wrong year in the end date.
    private static final int MAX_DAYS = 180;

    // SQL does not allow an empty IN list, and no class has ID 0
    private static final Set<Long> NO_IDS = Set.of(0L);

    private final ExamRepository examRepository;
    private final ExamClassRepository classRepository;
    private final AcademicErrors errors;


    // LIST

    @Override
    public List<ExamSummaryResponse> getExams(Long schoolId, Long yearId, ExamActor actor) {

        List<ExamListProjection> rows = examRepository.findExams(
                schoolId, yearId, actor.userId(), actor.superAdmin());

        if (rows.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        // The rows of one exam follow each other
        Map<Long, List<ExamListProjection>> exams = rows.stream()
                .filter(row -> row.getExamId() != null)
                .filter(row -> actor.superAdmin() || row.getClassId() != null)
                .collect(Collectors.groupingBy(
                        ExamListProjection::getExamId, LinkedHashMap::new, Collectors.toList()));

        return exams.values().stream().map(ExamServiceImpl::toSummary).toList();
    }

    private static ExamSummaryResponse toSummary(List<ExamListProjection> rows) {

        ExamListProjection exam = rows.get(0);

        return new ExamSummaryResponse(
                exam.getExamId(),
                exam.getExamName(),
                exam.getDescription(),
                exam.getStartDate(),
                exam.getEndDate(),
                exam.getExamStatus(),
                exam.getTotalClasses(),
                exam.getLockedClasses(),
                rows.stream()
                        .filter(row -> row.getClassId() != null)
                        .map(row -> new ExamSummaryResponse.MyClass(
                                row.getClassId(),
                                row.getClassName(),
                                row.getSectionName(),
                                row.getClassStatus(),
                                row.getClassTeacher() != 0))
                        .toList());
    }


    // ONE EXAM WITH THE PROGRESS OF EVERY CLASS

    @Override
    public ExamProgressResponse getExam(Long schoolId, Long examId) {

        List<ExamProgressProjection> rows = examRepository.findProgress(schoolId, examId);

        if (rows.isEmpty()) {
            throw examNotFound();
        }

        ExamProgressProjection exam = rows.get(0);

        return new ExamProgressResponse(
                exam.getExamId(),
                exam.getExamName(),
                exam.getDescription(),
                exam.getStartDate(),
                exam.getEndDate(),
                exam.getExamStatus(),
                exam.getAcademicYearId(),
                exam.getYearName(),
                rows.stream()
                        .map(row -> new ExamProgressResponse.ClassProgress(
                                row.getClassId(),
                                row.getClassName(),
                                row.getSectionName(),
                                ExamMapper.teacher(
                                        row.getClassTeacherId(), row.getEmployeeCode(),
                                        row.getFirstName(), row.getLastName(),
                                        row.getTeacherStatus()),
                                row.getClassStatus(),
                                row.getLockedAt(),
                                row.getStudents(),
                                row.getSubjects(),
                                row.getMarksEntered(),
                                row.getStudents() * row.getSubjects()))
                        .toList());
    }


    // CREATE, AS A DRAFT

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CreateExamResponse createExam(
            Long schoolId, Long userId, CreateExamRequest request) {

        ExamYearProjection year = examRepository
                .findYear(schoolId, request.academicYearId())
                .orElseThrow(() -> errors.yearNotFound(request.academicYearId()));

        if (AcademicErrors.isArchived(year.getYearStatus())) {
            throw errors.archived();
        }

        requireDates(request.startDate(), request.endDate(),
                year.getYearStart(), year.getYearEnd());

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        Exam exam = new Exam();
        exam.setSchoolId(schoolId);
        exam.setAcademicYearId(year.getAcademicYearId());
        exam.setExamName(AcademicErrors.clean(request.examName()));
        exam.setDescription(trimToNull(request.description()));
        exam.setStartDate(request.startDate());
        exam.setEndDate(request.endDate());
        exam.setCreatedBy(userId);
        exam.setCreatedAt(now);
        exam.setModifiedBy(userId);
        exam.setUpdatedAt(now);

        try {
            examRepository.saveAndFlush(exam);
        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE);
        }

        addClasses(schoolId, exam.getId(), year.getAcademicYearId(), userId,
                request.classIds() == null ? null : new TreeSet<>(request.classIds()));

        log.info("Exam created. examId={}, schoolId={}, yearId={}, by={}",
                exam.getId(), schoolId, year.getAcademicYearId(), userId);

        return new CreateExamResponse(exam.getId(), "Exam created successfully.");
    }

    // No list means every active class of the year

    private void addClasses(
            Long schoolId, Long examId, Long yearId, Long userId, Set<Long> classIds) {

        int added = classRepository.addClasses(
                schoolId, examId, yearId, classIds == null,
                classIds == null ? NO_IDS : classIds, userId);

        if (classIds == null && added == 0) {
            throw errors.conflict("This academic year has no active classes yet.");
        }

        if (classIds != null && added < classIds.size()) {
            throw errors.notFound(
                    "One or more classes are not active classes of this academic year.");
        }
    }


    // UPDATE. A class with marks cannot be taken out.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateExam(
            Long schoolId, Long userId, Long examId, UpdateExamRequest request) {

        LockedExamProjection exam = lockForChange(schoolId, examId);

        requireDates(request.startDate(), request.endDate(),
                exam.getYearStart(), exam.getYearEnd());

        try {
            examRepository.updateExam(
                    examId,
                    AcademicErrors.clean(request.examName()),
                    trimToNull(request.description()),
                    request.startDate(),
                    request.endDate(),
                    userId);
        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE);
        }

        if (request.classIds() != null) {
            updateClasses(schoolId, examId, exam.getAcademicYearId(), userId, request.classIds());
        }

        log.info("Exam updated. examId={}, classesSent={}, by={}",
                examId, request.classIds() != null, userId);
    }

    private void updateClasses(
            Long schoolId, Long examId, Long yearId, Long userId, List<Long> classIds) {

        Set<Long> added = new TreeSet<>(classIds);
        Set<Long> removed = new TreeSet<>(classRepository.lockClasses(examId));
        Set<Long> unchanged = new TreeSet<>(removed);

        unchanged.retainAll(added);
        added.removeAll(unchanged);
        removed.removeAll(unchanged);

        if (!removed.isEmpty()) {
            removeClasses(examId, removed);
        }

        if (!added.isEmpty()) {
            addClasses(schoolId, examId, yearId, userId, added);
        }
    }

    private void removeClasses(Long examId, Set<Long> classIds) {

        List<String> withMarks = classRepository.findClassesWithMarks(examId, classIds);

        if (!withMarks.isEmpty()) {
            throw errors.conflict("Marks are already saved for " + String.join(", ", withMarks)
                    + ". Please remove the marks first.");
        }

        classRepository.deleteSubjectsOfClasses(examId, classIds);
        classRepository.deleteClasses(examId, classIds);
    }


    // OPEN: from now on the teachers see it

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void openExam(Long schoolId, Long userId, Long examId) {

        if (lockForChange(schoolId, examId).getExamStatus() == ExamStatus.OPEN) {
            throw errors.conflict("This exam is already open.");
        }

        examRepository.openExam(examId, userId);

        log.info("Exam opened. examId={}, schoolId={}, by={}", examId, schoolId, userId);
    }


    // DELETE, as long as nobody has saved marks

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteExam(Long schoolId, Long userId, Long examId) {

        lockForChange(schoolId, examId);

        List<Long> classIds = classRepository.lockClasses(examId);

        if (!classIds.isEmpty()) {
            removeClasses(examId, new TreeSet<>(classIds));
        }

        examRepository.deleteExam(examId);

        log.info("Exam deleted. examId={}, schoolId={}, by={}", examId, schoolId, userId);
    }


    // OPEN A LOCKED CLASS AGAIN, to correct a mistake

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void reopenClass(Long schoolId, Long userId, Long examId, Long classId) {

        lockForChange(schoolId, examId);

        ExamClassProjection details = classRepository.lockClass(schoolId, examId, classId)
                .orElseThrow(() -> errors.notFound("The class was not found in this exam."));

        if (details.getClassStatus() != ExamClassStatus.LOCKED) {
            throw errors.conflict("The marks of this class are not locked.");
        }

        classRepository.reopen(examId, classId, userId);

        log.info("Exam class opened again. examId={}, classId={}, by={}",
                examId, classId, userId);
    }


    // CHECKS

    private LockedExamProjection lockForChange(Long schoolId, Long examId) {

        LockedExamProjection exam = examRepository.lockExam(schoolId, examId)
                .orElseThrow(this::examNotFound);

        if (AcademicErrors.isArchived(exam.getYearStatus())) {
            throw errors.archived();
        }

        return exam;
    }

    // The end may be after the year, because a semester's exam can be

    private static void requireDates(
            LocalDate start, LocalDate end, LocalDate yearStart, LocalDate yearEnd) {

        if (start.isBefore(yearStart) || start.isAfter(yearEnd)) {
            throw HrmsErrors.badRequest("The start date is not in the academic year.");
        }

        if (end.isBefore(start) || end.isAfter(start.plusDays(MAX_DAYS))) {
            throw HrmsErrors.badRequest("The end date must be on or after the start date, "
                    + "at most " + MAX_DAYS + " days later.");
        }
    }

    private ResponseStatusException examNotFound() {
        return errors.notFound("The exam was not found.");
    }

    private static String trimToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
