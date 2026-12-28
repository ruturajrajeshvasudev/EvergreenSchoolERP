package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.ExamResult;
import com.example.evergreenschool.domain.PromotionDecision;
import com.example.evergreenschool.domain.PromotionStatus;
import com.example.evergreenschool.dto.ApprovePromotionRequest;
import com.example.evergreenschool.dto.ClassPromotionResponse;
import com.example.evergreenschool.dto.ClassTeacherOfResponse;
import com.example.evergreenschool.dto.PromotionDecisionRequest;
import com.example.evergreenschool.dto.PromotionRequest;
import com.example.evergreenschool.dto.PromotionResponse;
import com.example.evergreenschool.dto.PromotionSummaryResponse;
import com.example.evergreenschool.dto.ReturnPromotionRequest;
import com.example.evergreenschool.dto.StudentResultResponse;
import com.example.evergreenschool.repository.ExamMarkRepository;
import com.example.evergreenschool.repository.PromotionRepository;
import com.example.evergreenschool.repository.projection.ExamResultProjection;
import com.example.evergreenschool.repository.projection.NextClassProjection;
import com.example.evergreenschool.repository.projection.PromotionClassProjection;
import com.example.evergreenschool.repository.projection.PromotionStudentProjection;
import com.example.evergreenschool.repository.projection.PromotionSummaryProjection;
import com.example.evergreenschool.security.ExamActor;
import com.example.evergreenschool.service.PromotionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Moves a whole class to the next academic year. The class teacher proposes, the Super Admin
 * decides. A student who failed is never promoted or repeated by the system.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PromotionServiceImpl implements PromotionService {

    private static final int NAMES_IN_MESSAGE = 5;

    private static final String CHANGED =
            "This class was changed in the meantime. Please open it again.";

    private final PromotionRepository promotionRepository;
    private final ExamMarkRepository markRepository;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // ONE CLASS WITH ITS STUDENTS

    @Override
    public ClassPromotionResponse getClass(Long schoolId, Long classId, ExamActor actor) {

        PromotionClassProjection details = requireAccess(
                promotionRepository.findClass(schoolId, classId).orElse(null), classId, actor);

        PromotionStatus status = details.getPromotionStatus();
        boolean approved = status == PromotionStatus.APPROVED;
        boolean open = !approved && canBePromoted(details);

        List<PromotionStudentProjection> students = promotionRepository.findStudents(
                classId, details.getNextYearId(), approved);
        Map<Long, StudentResultResponse> results = results(details);
        List<NextClassProjection> nextClasses = details.getNextYearId() == null
                ? List.of()
                : promotionRepository.findNextClasses(details.getNextYearId());

        return new ClassPromotionResponse(
                new ClassTeacherOfResponse(
                        details.getClassId(),
                        details.getClassName(),
                        details.getSectionName(),
                        details.getAcademicYearId(),
                        details.getYearName()),
                ExamMapper.teacher(
                        details.getClassTeacherId(), details.getEmployeeCode(),
                        details.getFirstName(), details.getLastName(),
                        details.getTeacherStatus()),
                details.getNextYearId() == null ? null : new ClassPromotionResponse.NextYear(
                        details.getNextYearId(), details.getNextYearName()),
                status,
                details.getRequestedAt(),
                nameOrNull(details.getRequestedByFirstName(), details.getRequestedByLastName()),
                details.getDecidedAt(),
                nameOrNull(details.getDecidedByFirstName(), details.getDecidedByLastName()),
                details.getNote(),
                details.getExamId() == null ? null : new ClassPromotionResponse.Exam(
                        details.getExamId(), details.getExamName(), details.getExamEndDate()),
                details.getOpenExams(),
                open && isClassTeacher(details, actor),
                open && actor.superAdmin(),
                nextClasses.stream()
                        .map(row -> new ClassPromotionResponse.NextClass(
                                row.getClassId(), row.getClassName(), row.getSectionName(),
                                row.getCapacity(), row.getStudents()))
                        .toList(),
                students.stream()
                        .map(row -> toStudent(row, results.get(row.getStudentId()), status))
                        .toList());
    }

    private static ClassPromotionResponse.Student toStudent(
            PromotionStudentProjection row, StudentResultResponse result, PromotionStatus status) {

        Decision decision;

        if (status == PromotionStatus.APPROVED) {
            decision = Decision.saved(row);
        } else if (row.getNewClassId() != null) {
            decision = Decision.open(row.getStudentId());
        } else if (status == null) {
            // Nothing was sent yet: everybody starts as promoted, except who failed
            decision = new Decision(row.getStudentId(),
                    failed(result) ? null : PromotionDecision.PROMOTE, null);
        } else {
            decision = savedUnlessFailed(row, result);
        }

        return new ClassPromotionResponse.Student(
                row.getStudentId(),
                row.getAdmissionNumber(),
                row.getRollNumber(),
                name(row),
                result == null ? null : result.result(),
                result == null ? null : result.percentage(),
                decision.decision(),
                decision.nextClassId(),
                row.getNewClassId());
    }


    // EVERY CLASS OF A YEAR

    @Override
    public List<PromotionSummaryResponse> getClasses(Long schoolId, Long yearId) {

        List<PromotionSummaryProjection> rows =
                promotionRepository.findSummaries(schoolId, yearId);

        if (rows.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        return rows.stream()
                .filter(row -> row.getClassId() != null)
                .map(row -> new PromotionSummaryResponse(
                        row.getClassId(),
                        row.getClassName(),
                        row.getSectionName(),
                        ExamMapper.teacher(
                                row.getClassTeacherId(), row.getEmployeeCode(),
                                row.getFirstName(), row.getLastName(), row.getTeacherStatus()),
                        row.getPromotionStatus(),
                        row.getRequestedAt(),
                        row.getDecidedAt(),
                        row.getStudents(),
                        row.getAlreadyInNewYear()))
                .toList();
    }


    // REQUEST. Nobody moves yet.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PromotionResponse request(
            Long schoolId, Long classId, ExamActor actor, PromotionRequest request) {

        PromotionClassProjection details = lockClass(schoolId, classId, actor);

        if (!isClassTeacher(details, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the class teacher sends the request. You can approve the class directly.");
        }

        requireOpen(details);

        Group group = lockGroup(details);
        requireDefault(request.nextClassId(), request.lastClass());

        Map<Long, Decision> decisions =
                group.defaults(request.nextClassId(), request.lastClass());
        Map<Long, Decision> sent =
                group.checked(request.exceptions(), request.nextClassId());

        requireTeacherMayDecide(group, sent.values());
        decisions.putAll(sent);

        promotionRepository.saveDecisions(classId, toJson(decisions.values()));
        promotionRepository.saveRequest(classId, actor.userId());

        PromotionResponse answer = answer(
                "Promotion request sent to the Super Admin.", decisions.values(), group);

        log.info("Promotion requested. schoolId={}, classId={}, students={}, "
                        + "withoutDecision={}, by={}",
                schoolId, classId, decisions.size(), answer.withoutDecision(), actor.userId());

        return answer;
    }

    // To repeat a student, or to let one pass who failed, is for the management

    private static void requireTeacherMayDecide(Group group, Collection<Decision> sent) {

        List<String> refused = sent.stream()
                .filter(decision -> decision.decision() == PromotionDecision.REPEAT
                        || (group.failed(decision.studentId())
                        && decision.decision() != null
                        && decision.decision() != PromotionDecision.LEFT))
                .map(decision -> group.name(decision.studentId()))
                .toList();

        if (!refused.isEmpty()) {
            throw HrmsErrors.badRequest("Only the Super Admin can decide who repeats, and what "
                    + "happens to a student who failed. Please leave the decision empty for: "
                    + shorten(refused) + ".");
        }
    }


    // APPROVE. Either the whole class moves or nobody.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PromotionResponse approve(
            Long schoolId, Long classId, ExamActor actor, ApprovePromotionRequest request) {

        PromotionClassProjection details = lockClass(schoolId, classId, actor);
        requireOpen(details);

        boolean requested = details.getPromotionStatus() == PromotionStatus.REQUESTED;

        if (!Objects.equals(request.requestedAt(), requested ? details.getRequestedAt() : null)) {
            throw errors.conflict(CHANGED);
        }

        Group group = lockGroup(details);
        Map<Long, Decision> decisions;

        if (requested) {
            if (request.nextClassId() != null || request.lastClass()) {
                throw HrmsErrors.badRequest("This class has a request. "
                        + "Please send only the students whose decision changes.");
            }
            decisions = group.requested();
        } else {
            requireDefault(request.nextClassId(), request.lastClass());
            decisions = group.defaults(request.nextClassId(), request.lastClass());
        }

        decisions.putAll(group.checked(request.decisions(), request.nextClassId()));

        requireDecided(group, decisions.values());
        group.requireActiveClasses(decisions.values());

        promotionRepository.saveDecisions(classId, toJson(decisions.values()));
        move(details, decisions.values(), actor);
        promotionRepository.saveOutcome(
                classId, PromotionStatus.APPROVED.name(), null, actor.userId());

        PromotionResponse answer =
                answer("Class promoted successfully.", decisions.values(), group);

        log.info("Class promoted. schoolId={}, classId={}, nextYearId={}, promoted={}, "
                        + "repeated={}, left={}, passedOut={}, requested={}, by={}",
                schoolId, classId, details.getNextYearId(), answer.promoted(), answer.repeated(),
                answer.left(), answer.passedOut(), requested, actor.userId());

        return answer;
    }

    private void requireDecided(Group group, Collection<Decision> decisions) {

        List<String> open = decisions.stream()
                .filter(decision -> decision.decision() == null)
                .map(decision -> group.name(decision.studentId()))
                .toList();

        if (!open.isEmpty()) {
            throw errors.conflict("Please decide first what happens to: " + shorten(open) + ".");
        }
    }

    private void move(
            PromotionClassProjection details, Collection<Decision> decisions, ExamActor actor) {

        long staying = decisions.stream()
                .filter(decision -> decision.decision().staysInSchool())
                .count();

        if (staying > 0) {

            int added;

            // Somebody was added to the new year by hand at the same moment
            try {
                added = promotionRepository.addToNextYear(
                        details.getClassId(), details.getNextYearId(), actor.userId());
            } catch (DataIntegrityViolationException exception) {
                throw errors.duplicate(exception, CHANGED);
            }

            if (added != staying) {
                throw errors.conflict(CHANGED);
            }
        }

        if (staying < decisions.size()) {
            promotionRepository.closeStudents(details.getClassId(), actor.userId());
        }
    }


    // RETURN

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void returnRequest(
            Long schoolId, Long classId, ExamActor actor, ReturnPromotionRequest request) {

        PromotionClassProjection details = lockClass(schoolId, classId, actor);

        if (details.getPromotionStatus() != PromotionStatus.REQUESTED) {
            throw errors.conflict("This class has no open promotion request.");
        }

        promotionRepository.saveOutcome(classId, PromotionStatus.RETURNED.name(),
                AcademicErrors.clean(request.reason()), actor.userId());

        log.info("Promotion request returned. schoolId={}, classId={}, by={}",
                schoolId, classId, actor.userId());
    }


    // CHECKS

    private PromotionClassProjection lockClass(Long schoolId, Long classId, ExamActor actor) {

        promotionRepository.lockClass(schoolId, classId);

        return requireAccess(
                promotionRepository.findClass(schoolId, classId).orElse(null), classId, actor);
    }

    // A teacher gets the same answer for a class of somebody else, of an old year, and for
    // one that does not exist, so that nobody can find out which IDs exist

    private PromotionClassProjection requireAccess(
            PromotionClassProjection details, Long classId, ExamActor actor) {

        if (actor.superAdmin()) {
            if (details == null) {
                throw errors.notFound("The class was not found.");
            }
        } else if (details == null
                || !isClassTeacher(details, actor)
                || details.getYearStatus() != AcademicYearStatus.CURRENT) {

            log.warn("Promotion refused: not the class teacher. userId={}, classId={}",
                    actor.userId(), classId);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not the class teacher of this class.");
        }

        if (details.getStudentsEnabled() == 0) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Your school does not have the Student Management module.");
        }

        return details;
    }

    private static boolean isClassTeacher(PromotionClassProjection details, ExamActor actor) {
        return actor.userId().equals(details.getClassTeacherId());
    }

    // The current year, and also the last one after the year was switched, so that a class
    // that was forgotten can still move

    private static boolean canBePromoted(PromotionClassProjection details) {
        return details.getYearStatus() != AcademicYearStatus.UPCOMING
                && details.getNextYearId() != null
                && details.getNextYearStatus() != AcademicYearStatus.ARCHIVED;
    }

    private void requireOpen(PromotionClassProjection details) {

        if (details.getPromotionStatus() == PromotionStatus.APPROVED) {
            throw errors.conflict("This class was already promoted.");
        }

        if (details.getYearStatus() == AcademicYearStatus.UPCOMING) {
            throw errors.conflict("This academic year has not started yet.");
        }

        if (details.getNextYearId() == null) {
            throw errors.conflict("The next academic year is not prepared yet.");
        }

        if (!canBePromoted(details)) {
            throw errors.archived();
        }
    }

    private static void requireDefault(Long nextClassId, boolean lastClass) {

        if ((nextClassId == null) != lastClass) {
            throw HrmsErrors.badRequest("Please select the new class, "
                    + "or that this is the last class.");
        }
    }


    // THE STUDENTS OF THE CLASS, THEIR RESULTS, AND THE CLASSES THEY CAN GO TO

    private Group lockGroup(PromotionClassProjection details) {

        List<PromotionStudentProjection> students = promotionRepository.lockStudents(
                details.getClassId(), details.getNextYearId(), false);

        if (students.isEmpty()) {
            throw errors.conflict("This class has no active students.");
        }

        return new Group(details, students, results(details),
                promotionRepository.findNextClasses(details.getNextYearId()));
    }

    private Map<Long, StudentResultResponse> results(PromotionClassProjection details) {

        if (details.getExamId() == null) {
            return Map.of();
        }

        ExamResultCalculator calculator = new ExamResultCalculator(List.of());

        return markRepository.findResults(details.getExamId(), details.getClassId(), null).stream()
                .collect(Collectors.groupingBy(
                        ExamResultProjection::getStudentId,
                        Collectors.collectingAndThen(
                                Collectors.toList(), calculator::calculate)));
    }

    private static boolean failed(StudentResultResponse result) {
        return result != null && result.result() == ExamResult.FAIL;
    }

    // The marks can be opened and changed after the request, so a student who failed since
    // then also needs a decision of the Super Admin

    private static Decision savedUnlessFailed(
            PromotionStudentProjection row, StudentResultResponse result) {

        return failed(result) && row.getDecision() != PromotionDecision.LEFT
                ? Decision.open(row.getStudentId())
                : Decision.saved(row);
    }


    // The names are those that the update reads

    record Decision(Long studentId, PromotionDecision decision, Long nextClassId) {

        private static Decision open(Long studentId) {
            return new Decision(studentId, null, null);
        }

        private static Decision saved(PromotionStudentProjection row) {
            return new Decision(row.getStudentId(), row.getDecision(), row.getNextClassId());
        }
    }


    private static final class Group {

        private final PromotionClassProjection details;
        private final Map<Long, PromotionStudentProjection> students = new LinkedHashMap<>();
        private final Map<Long, StudentResultResponse> results;
        private final Map<Long, NextClassProjection> classes = new LinkedHashMap<>();

        private Group(
                PromotionClassProjection details,
                List<PromotionStudentProjection> students,
                Map<Long, StudentResultResponse> results,
                List<NextClassProjection> classes) {

            this.details = details;
            this.results = results;
            students.forEach(row -> this.students.put(row.getStudentId(), row));
            classes.forEach(row -> this.classes.put(row.getClassId(), row));
        }

        private String name(Long studentId) {
            return PromotionServiceImpl.name(students.get(studentId));
        }

        private boolean failed(Long studentId) {
            return PromotionServiceImpl.failed(results.get(studentId));
        }

        // Somebody placed them in the new year by hand. They keep that class.
        private List<PromotionStudentProjection> placed() {
            return students.values().stream()
                    .filter(row -> row.getNewClassId() != null)
                    .toList();
        }

        private List<PromotionStudentProjection> open() {
            return students.values().stream()
                    .filter(row -> row.getNewClassId() == null)
                    .toList();
        }

        private Map<Long, Decision> requested() {

            Map<Long, Decision> decisions = new LinkedHashMap<>();
            open().forEach(row -> decisions.put(row.getStudentId(),
                    savedUnlessFailed(row, results.get(row.getStudentId()))));
            return decisions;
        }

        private Map<Long, Decision> defaults(Long nextClassId, boolean lastClass) {

            if (nextClassId != null) {
                requirePromotable(nextClassId);
            }

            Map<Long, Decision> decisions = new LinkedHashMap<>();

            open().forEach(row -> {
                Long id = row.getStudentId();
                decisions.put(id, failed(id) ? Decision.open(id) : new Decision(id,
                        lastClass ? PromotionDecision.PASSED_OUT : PromotionDecision.PROMOTE,
                        nextClassId));
            });

            return decisions;
        }

        // What the user has selected for single students

        private Map<Long, Decision> checked(
                List<PromotionDecisionRequest> sent, Long nextClassId) {

            Map<Long, Decision> decisions = new LinkedHashMap<>();

            if (sent == null) {
                return decisions;
            }

            Set<Long> unknown = new TreeSet<>();

            for (PromotionDecisionRequest item : sent) {

                PromotionStudentProjection student = students.get(item.studentId());

                if (student == null) {
                    unknown.add(item.studentId());
                } else if (student.getNewClassId() != null) {
                    throw HrmsErrors.badRequest(PromotionServiceImpl.name(student)
                            + " already has a class in the new year.");
                } else if (decisions.put(item.studentId(), check(item, nextClassId)) != null) {
                    throw HrmsErrors.badRequest("Every student can be sent only once.");
                }
            }

            if (!unknown.isEmpty()) {
                throw HrmsErrors.badRequest("These students are not active students of this class: "
                        + shorten(unknown.stream().map(String::valueOf).toList()) + ".");
            }

            return decisions;
        }

        private Decision check(PromotionDecisionRequest item, Long nextClassId) {

            boolean needsClass = item.decision() != null && item.decision().staysInSchool();
            Long classId = item.nextClassId();

            if (!needsClass) {
                if (classId != null) {
                    throw HrmsErrors.badRequest(
                            "A new class is only for students who are promoted or repeat.");
                }
                return new Decision(item.studentId(), item.decision(), null);
            }

            if (item.decision() == PromotionDecision.REPEAT) {
                classId = classId != null ? classId : sameClass();
                requireKnown(classId);
            } else {
                classId = classId != null ? classId : nextClassId;
                if (classId == null) {
                    throw HrmsErrors.badRequest(
                            "Please select the new class of " + name(item.studentId()) + ".");
                }
                requirePromotable(classId);
            }

            return new Decision(item.studentId(), item.decision(), classId);
        }

        private Long sameClass() {

            return classes.values().stream()
                    .filter(row -> row.getClassName().equalsIgnoreCase(details.getClassName()))
                    .filter(row -> Objects.equals(row.getSectionName(), details.getSectionName()))
                    .map(NextClassProjection::getClassId)
                    .findFirst()
                    .orElseThrow(() -> HrmsErrors.badRequest("The next year has no "
                            + ExamMapper.name(details.getClassName(), details.getSectionName())
                            + ". Please select the class for the students who repeat."));
        }

        private void requireKnown(Long classId) {

            if (!classes.containsKey(classId)) {
                throw HrmsErrors.badRequest("The new class is not an active class of "
                        + details.getNextYearName() + ".");
            }
        }

        // Class 9 to Class 9 would repeat everybody without anyone deciding it

        private void requirePromotable(Long classId) {

            requireKnown(classId);

            if (classes.get(classId).getClassName().equalsIgnoreCase(details.getClassName())) {
                throw HrmsErrors.badRequest("The new class is the same class. "
                        + "Students who stay in it must be selected as repeating.");
            }
        }

        // A class can become inactive after the request

        private void requireActiveClasses(Collection<Decision> decisions) {

            List<String> without = decisions.stream()
                    .filter(decision -> decision.nextClassId() != null)
                    .filter(decision -> !classes.containsKey(decision.nextClassId()))
                    .map(decision -> name(decision.studentId()))
                    .toList();

            if (!without.isEmpty()) {
                throw HrmsErrors.conflict("The new class is no longer active. "
                        + "Please select another one for: " + shorten(without) + ".");
            }
        }
    }


    // HELPERS

    private PromotionResponse answer(
            String message, Collection<Decision> decisions, Group group) {

        return new PromotionResponse(
                message,
                count(decisions, PromotionDecision.PROMOTE),
                count(decisions, PromotionDecision.REPEAT),
                count(decisions, PromotionDecision.LEFT),
                count(decisions, PromotionDecision.PASSED_OUT),
                count(decisions, null),
                group.placed().size());
    }

    private static int count(Collection<Decision> decisions, PromotionDecision value) {
        return (int) decisions.stream()
                .filter(decision -> decision.decision() == value)
                .count();
    }

    private String toJson(Collection<Decision> decisions) {
        return jsonMapper.writeValueAsString(new ArrayList<>(decisions));
    }

    private static String name(PromotionStudentProjection row) {
        return ExamMapper.name(row.getFirstName(), row.getMiddleName(), row.getLastName());
    }

    private static String nameOrNull(String firstName, String lastName) {
        return firstName == null ? null : ExamMapper.name(firstName, lastName);
    }

    private static String shorten(List<String> names) {
        return names.size() <= NAMES_IN_MESSAGE
                ? String.join(", ", names)
                : String.join(", ", names.subList(0, NAMES_IN_MESSAGE))
                + " and " + (names.size() - NAMES_IN_MESSAGE) + " more";
    }
}
