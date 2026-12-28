package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.ExamClassResponse;
import com.example.evergreenschool.dto.ExamMarksResponse;
import com.example.evergreenschool.dto.SaveExamMarksRequest;
import com.example.evergreenschool.dto.SaveExamMarksResponse;
import com.example.evergreenschool.dto.SetExamSubjectsRequest;
import com.example.evergreenschool.repository.ExamClassRepository;
import com.example.evergreenschool.repository.ExamMarkRepository;
import com.example.evergreenschool.repository.ExamRepository;
import com.example.evergreenschool.repository.ExamSubjectRepository;
import com.example.evergreenschool.repository.projection.ExamClassProjection;
import com.example.evergreenschool.repository.projection.ExamMarkProjection;
import com.example.evergreenschool.repository.projection.ExamMissingProjection;
import com.example.evergreenschool.repository.projection.ExamSubjectMarksProjection;
import com.example.evergreenschool.repository.projection.ExamSubjectProjection;
import com.example.evergreenschool.security.ExamActor;
import com.example.evergreenschool.service.ExamMarkService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExamMarkServiceImpl implements ExamMarkService {

    private static final int NAMES_IN_MESSAGE = 5;

    private final ExamRepository examRepository;
    private final ExamClassRepository classRepository;
    private final ExamSubjectRepository subjectRepository;
    private final ExamMarkRepository markRepository;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // ONE CLASS WITH ITS SUBJECTS

    @Override
    public ExamClassResponse getClass(
            Long schoolId, Long examId, Long classId, ExamActor actor) {

        ExamClassProjection details = ExamAccess.requireVisible(
                classRepository.findClass(schoolId, examId, classId), actor);

        boolean manager = ExamAccess.managesClass(details, actor);

        List<ExamSubjectProjection> subjects = classRepository.findSubjects(
                examId, classId, manager ? null : actor.userId());

        if (!manager && subjects.isEmpty()) {
            throw ExamAccess.refused(actor);
        }

        boolean open = ExamAccess.isOpen(details);

        return new ExamClassResponse(
                details.getExamId(),
                details.getExamName(),
                details.getStartDate(),
                details.getEndDate(),
                details.getExamStatus(),
                ExamMapper.classDetails(details),
                ExamMapper.classTeacher(details),
                details.getClassStatus(),
                details.getLockedAt(),
                details.getReopenedAt(),
                manager && open,
                manager && open && isComplete(subjects),
                subjects.stream()
                        .map(row -> toSubject(row, open))
                        .toList());
    }

    private static boolean isComplete(List<ExamSubjectProjection> subjects) {

        List<ExamSubjectProjection> inExam = subjects.stream()
                .filter(row -> row.getExamSubjectId() != null)
                .toList();

        return !inExam.isEmpty() && inExam.stream().allMatch(row ->
                row.getStudents() > 0 && row.getStudents().equals(row.getEntered()));
    }

    private static ExamClassResponse.Subject toSubject(ExamSubjectProjection row, boolean open) {

        boolean inExam = row.getExamSubjectId() != null;

        return new ExamClassResponse.Subject(
                row.getSubjectId(),
                row.getSubjectName(),
                row.getSubjectCode(),
                ExamMapper.teacher(
                        row.getTeacherId(), row.getEmployeeCode(),
                        row.getFirstName(), row.getLastName(), row.getTeacherStatus()),
                inExam,
                ExamMapper.plain(row.getTheoryMaxMarks()),
                ExamMapper.plain(row.getTheoryPassingMarks()),
                ExamMapper.plain(row.getPracticalMaxMarks()),
                ExamMapper.plain(row.getPracticalPassingMarks()),
                row.getStudents(),
                row.getEntered(),
                open && inExam);
    }


    // WHAT EVERY SUBJECT IS OUT OF. The request has all subjects of the exam.

    // Marks that are already saved are only removed after a confirmation

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void setSubjects(
            Long schoolId, Long examId, Long classId, ExamActor actor,
            SetExamSubjectsRequest request, boolean removeMarks) {

        Map<Long, SetExamSubjectsRequest.Subject> subjects = checkedSubjects(request);

        ExamClassProjection details = lockVisible(schoolId, examId, classId, actor);
        ExamAccess.requireManager(details, actor);
        ExamAccess.requireOpen(details, errors);

        Map<Long, ExamSubjectMarksProjection> saved = new LinkedHashMap<>();
        subjectRepository.findSavedMarks(examId, classId)
                .forEach(row -> saved.put(row.getSubjectId(), row));

        if (!saved.keySet().containsAll(subjects.keySet())) {
            throw HrmsErrors.badRequest("A subject is not an active subject of this class.");
        }

        Set<Long> removed = new TreeSet<>();
        Set<Long> partRemoved = new TreeSet<>();
        List<String> withMarks = new ArrayList<>();

        for (ExamSubjectMarksProjection row : saved.values()) {

            SetExamSubjectsRequest.Subject subject = subjects.get(row.getSubjectId());

            if (subject == null) {
                if (row.getInExam() != 0) {
                    removed.add(row.getSubjectId());
                    if (row.getSavedMarks() > 0) {
                        withMarks.add(row.getSubjectName());
                    }
                }
                continue;
            }

            requireRoomForMarks(row, subject);

            if ((subject.theoryMaxMarks() == null && row.getTheoryEntries() > 0)
                    || (subject.practicalMaxMarks() == null && row.getPracticalEntries() > 0)) {
                partRemoved.add(row.getSubjectId());
                withMarks.add(row.getSubjectName());
            }
        }

        if (!withMarks.isEmpty() && !removeMarks) {
            throw errors.conflict("Marks are already saved for "
                    + String.join(", ", withMarks) + ". Please confirm that they are removed.");
        }

        if (!removed.isEmpty()) {
            subjectRepository.deleteMarks(examId, removed);
            subjectRepository.deleteSubjects(examId, removed);
        }

        subjectRepository.saveSubjects(schoolId, examId, classId,
                jsonMapper.writeValueAsString(subjects.values()), actor.userId());

        if (!partRemoved.isEmpty()) {
            subjectRepository.clearRemovedParts(examId, partRemoved, actor.userId());
        }

        log.info("Exam subjects saved. examId={}, classId={}, subjects={}, removed={}, "
                        + "marksRemovedFrom={}, by={}",
                examId, classId, subjects.size(), removed, withMarks.size(), actor.userId());
    }

    private static Map<Long, SetExamSubjectsRequest.Subject> checkedSubjects(
            SetExamSubjectsRequest request) {

        Map<Long, SetExamSubjectsRequest.Subject> subjects = new LinkedHashMap<>();

        for (SetExamSubjectsRequest.Subject subject : request.subjects()) {

            requirePart("Theory", subject.theoryMaxMarks(), subject.theoryPassingMarks());
            requirePart("Practical", subject.practicalMaxMarks(), subject.practicalPassingMarks());

            if (subject.theoryMaxMarks() == null && subject.practicalMaxMarks() == null) {
                throw HrmsErrors.badRequest(
                        "Please enter the maximum marks for theory, practical or both.");
            }

            if (subjects.put(subject.subjectId(), subject) != null) {
                throw HrmsErrors.badRequest("Every subject can be added only once.");
            }
        }

        return subjects;
    }

    private static void requirePart(String part, BigDecimal maxMarks, BigDecimal passingMarks) {

        if ((maxMarks == null) != (passingMarks == null)) {
            throw HrmsErrors.badRequest(
                    part + " needs both the maximum and the passing marks.");
        }

        if (maxMarks != null && passingMarks.compareTo(maxMarks) > 0) {
            throw HrmsErrors.badRequest(
                    part + ": the passing marks cannot be more than the maximum marks.");
        }
    }

    private void requireRoomForMarks(
            ExamSubjectMarksProjection row, SetExamSubjectsRequest.Subject subject) {

        if (isLess(subject.theoryMaxMarks(), row.getHighestTheory())
                || isLess(subject.practicalMaxMarks(), row.getHighestPractical())) {
            throw errors.conflict(row.getSubjectName()
                    + " already has a student with more marks than the new maximum. "
                    + "Please correct the marks first.");
        }
    }

    private static boolean isLess(BigDecimal maxMarks, BigDecimal highest) {
        return maxMarks != null && highest != null && maxMarks.compareTo(highest) < 0;
    }


    // THE STUDENTS WITH THEIR MARKS IN ONE SUBJECT

    @Override
    public ExamMarksResponse getMarks(
            Long schoolId, Long examId, Long classId, Long subjectId, ExamActor actor) {

        ExamClassProjection details = ExamAccess.requireVisible(
                classRepository.findClass(schoolId, examId, classId), actor);
        List<ExamMarkProjection> rows = findMarks(details, subjectId, actor);
        ExamMarkProjection subject = rows.get(0);

        return new ExamMarksResponse(
                details.getExamId(),
                details.getExamName(),
                ExamMapper.classDetails(details),
                details.getClassStatus(),
                ExamAccess.isOpen(details),
                new ExamMarksResponse.Subject(
                        subject.getSubjectId(),
                        subject.getSubjectName(),
                        subject.getSubjectCode(),
                        ExamMapper.teacher(
                                subject.getTeacherId(), subject.getEmployeeCode(),
                                subject.getTeacherFirstName(), subject.getTeacherLastName(),
                                subject.getTeacherStatus()),
                        ExamMapper.plain(subject.getTheoryMaxMarks()),
                        ExamMapper.plain(subject.getTheoryPassingMarks()),
                        ExamMapper.plain(subject.getPracticalMaxMarks()),
                        ExamMapper.plain(subject.getPracticalPassingMarks())),
                students(rows)
                        .map(ExamMarkServiceImpl::toStudent)
                        .toList());
    }

    private static ExamMarksResponse.Student toStudent(ExamMarkProjection row) {

        Entry entry = Entry.saved(row);

        return new ExamMarksResponse.Student(
                row.getStudentId(),
                row.getRollNumber(),
                name(row),
                entry.theory(),
                entry.theoryAbsent(),
                entry.practical(),
                entry.practicalAbsent(),
                entry.notApplicable(),
                entry.isComplete(row),
                row.getSavedAt() == null ? null
                        : ExamMapper.name(row.getSavedByFirstName(), row.getSavedByLastName()),
                row.getSavedAt());
    }


    // SAVE THE MARKS OF ONE SUBJECT. Either all of them are saved or none.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SaveExamMarksResponse saveMarks(
            Long schoolId, Long examId, Long classId, Long subjectId, ExamActor actor,
            SaveExamMarksRequest request) {

        ExamClassProjection details = lockVisible(schoolId, examId, classId, actor);
        List<ExamMarkProjection> rows = findMarks(details, subjectId, actor);
        ExamAccess.requireOpen(details, errors);

        Map<Long, Entry> sent = checkedEntries(request, rows);
        List<Entry> changed = new ArrayList<>();
        List<Long> cleared = new ArrayList<>();
        int students = 0;
        int complete = 0;

        for (ExamMarkProjection row : students(rows).toList()) {

            Entry before = Entry.saved(row);
            Entry entry = sent.getOrDefault(row.getStudentId(), before);

            students++;
            complete += entry.isComplete(row) ? 1 : 0;

            // Who saved a mark stays correct, because unchanged marks are not saved again
            if (entry.isEmpty() && row.getSavedAt() != null) {
                cleared.add(row.getStudentId());
            } else if (!entry.equals(before)) {
                changed.add(entry);
            }
        }

        Long examSubjectId = rows.get(0).getExamSubjectId();

        if (!cleared.isEmpty()) {
            markRepository.deleteMarks(examSubjectId, cleared);
        }

        if (!changed.isEmpty()) {
            markRepository.saveMarks(examSubjectId, schoolId,
                    jsonMapper.writeValueAsString(changed), actor.userId());
        }

        log.info("Exam marks saved. examId={}, classId={}, subjectId={}, changed={}, "
                        + "cleared={}, by={}",
                examId, classId, subjectId, changed.size(), cleared.size(), actor.userId());

        return new SaveExamMarksResponse("Marks saved successfully.", students, complete);
    }

    private static Map<Long, Entry> checkedEntries(
            SaveExamMarksRequest request, List<ExamMarkProjection> rows) {

        ExamMarkProjection subject = rows.get(0);
        Map<Long, Entry> entries = new LinkedHashMap<>();

        for (SaveExamMarksRequest.Mark mark : request.marks()) {
            if (entries.put(mark.studentId(), Entry.sent(mark)) != null) {
                throw HrmsErrors.badRequest("Every student can be sent only once.");
            }
        }

        Set<Long> unknown = new TreeSet<>(entries.keySet());
        students(rows).forEach(row -> unknown.remove(row.getStudentId()));

        if (!unknown.isEmpty()) {
            throw HrmsErrors.badRequest("These students are not in this class for this exam: "
                    + shorten(unknown.stream().map(String::valueOf).toList()) + ".");
        }

        List<String> tooMany = new ArrayList<>();

        students(rows).forEach(row -> {

            Entry entry = entries.get(row.getStudentId());

            if (entry != null) {
                entry.requireValid(name(row), subject);
                if (isLess(subject.getTheoryMaxMarks(), entry.theory())
                        || isLess(subject.getPracticalMaxMarks(), entry.practical())) {
                    tooMany.add(name(row));
                }
            }
        });

        if (!tooMany.isEmpty()) {
            throw HrmsErrors.badRequest("The marks are more than the maximum for: "
                    + shorten(tooMany) + ".");
        }

        return entries;
    }


    // LOCK: when every student has marks in every subject of the exam

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void lockClass(Long schoolId, Long examId, Long classId, ExamActor actor) {

        // Two classes of one exam are locked one after the other, so that a student who
        // just changed class cannot get a result in both
        examRepository.lockExam(schoolId, examId);

        ExamClassProjection details = lockVisible(schoolId, examId, classId, actor);
        ExamAccess.requireManager(details, actor);
        ExamAccess.requireOpen(details, errors);

        List<ExamMissingProjection> subjects = markRepository.findMissing(examId, classId);

        if (subjects.isEmpty()) {
            throw errors.conflict("Please enter first what the subjects are out of.");
        }

        if (subjects.get(0).getStudents() == 0) {
            throw errors.conflict("This class has no students.");
        }

        List<String> missing = subjects.stream()
                .filter(row -> row.getMissing() > 0)
                .map(row -> row.getSubjectName() + " (" + row.getMissing()
                        + (row.getMissing() == 1 ? " student)" : " students)"))
                .toList();

        if (!missing.isEmpty()) {
            throw errors.conflict("Marks are still missing: " + String.join(", ", missing) + ".");
        }

        classRepository.saveLock(
                examId, classId, subjects.get(0).getStudentIds(), actor.userId());

        log.info("Exam class locked. examId={}, classId={}, students={}, by={}",
                examId, classId, subjects.get(0).getStudents(), actor.userId());
    }


    // CHECKS

    private ExamClassProjection lockVisible(
            Long schoolId, Long examId, Long classId, ExamActor actor) {

        return ExamAccess.requireVisible(
                classRepository.lockClass(schoolId, examId, classId), actor);
    }

    // The subject on every row. Only for somebody who may enter its marks.

    private List<ExamMarkProjection> findMarks(
            ExamClassProjection details, Long subjectId, ExamActor actor) {

        List<ExamMarkProjection> rows = markRepository.findMarks(
                details.getExamId(), details.getClassId(), subjectId);

        if (!ExamAccess.entersMarks(
                details, rows.isEmpty() ? null : rows.get(0).getTeacherId(), actor)) {
            throw ExamAccess.refused(actor);
        }

        if (rows.isEmpty()) {
            throw errors.notFound("The subject was not found in this class.");
        }

        if (rows.get(0).getExamSubjectId() == null) {
            throw errors.conflict("The class teacher has not entered yet what "
                    + rows.get(0).getSubjectName() + " is out of.");
        }

        return rows;
    }


    // What is entered for one student. The names are those that the insert reads.

    record Entry(
            Long studentId,
            BigDecimal theory,
            boolean theoryAbsent,
            BigDecimal practical,
            boolean practicalAbsent,
            boolean notApplicable) {

        private static Entry sent(SaveExamMarksRequest.Mark mark) {
            return new Entry(
                    mark.studentId(),
                    ExamMapper.plain(mark.theory()),
                    Boolean.TRUE.equals(mark.theoryAbsent()),
                    ExamMapper.plain(mark.practical()),
                    Boolean.TRUE.equals(mark.practicalAbsent()),
                    Boolean.TRUE.equals(mark.notApplicable()));
        }

        private static Entry saved(ExamMarkProjection row) {
            return new Entry(
                    row.getStudentId(),
                    ExamMapper.plain(row.getTheoryMarks()),
                    Boolean.TRUE.equals(row.getTheoryAbsent()),
                    ExamMapper.plain(row.getPracticalMarks()),
                    Boolean.TRUE.equals(row.getPracticalAbsent()),
                    Boolean.TRUE.equals(row.getNotApplicable()));
        }

        private boolean hasTheory() {
            return theory != null || theoryAbsent;
        }

        private boolean hasPractical() {
            return practical != null || practicalAbsent;
        }

        private boolean isEmpty() {
            return !hasTheory() && !hasPractical() && !notApplicable;
        }

        private boolean isComplete(ExamMarkProjection subject) {
            return notApplicable
                    || ((subject.getTheoryMaxMarks() == null || hasTheory())
                    && (subject.getPracticalMaxMarks() == null || hasPractical()));
        }

        private void requireValid(String student, ExamMarkProjection subject) {

            if ((theory != null && theoryAbsent) || (practical != null && practicalAbsent)) {
                throw HrmsErrors.badRequest(
                        student + " cannot have marks and be absent at the same time.");
            }

            if (notApplicable && (hasTheory() || hasPractical())) {
                throw HrmsErrors.badRequest(student
                        + " cannot have marks or be absent when the subject does not apply.");
            }

            if (subject.getTheoryMaxMarks() == null && hasTheory()) {
                throw HrmsErrors.badRequest(subject.getSubjectName() + " has no theory marks.");
            }

            if (subject.getPracticalMaxMarks() == null && hasPractical()) {
                throw HrmsErrors.badRequest(subject.getSubjectName() + " has no practical marks.");
            }
        }
    }


    // HELPERS

    private static Stream<ExamMarkProjection> students(List<ExamMarkProjection> rows) {
        return rows.stream().filter(row -> row.getStudentId() != null);
    }

    private static String name(ExamMarkProjection row) {
        return ExamMapper.name(row.getFirstName(), row.getMiddleName(), row.getLastName());
    }

    private static String shorten(List<String> names) {
        return names.size() <= NAMES_IN_MESSAGE
                ? String.join(", ", names)
                : String.join(", ", names.subList(0, NAMES_IN_MESSAGE))
                + " and " + (names.size() - NAMES_IN_MESSAGE) + " more";
    }
}
