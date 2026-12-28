package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamStatus;
import com.example.evergreenschool.repository.projection.ExamClassProjection;
import com.example.evergreenschool.security.ExamActor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

/**
 * Who may do what with one class in an exam, and when. The only place with these rules.
 */
@Slf4j
final class ExamAccess {

    private ExamAccess() {
    }


    // The class teacher and the Super Admin: maximum marks, all subjects, lock, results

    static boolean managesClass(ExamClassProjection details, ExamActor actor) {
        return actor.superAdmin() || actor.userId().equals(details.getClassTeacherId());
    }

    // A subject teacher only their own subject

    static boolean entersMarks(
            ExamClassProjection details, Long subjectTeacherId, ExamActor actor) {
        return managesClass(details, actor) || actor.userId().equals(subjectTeacherId);
    }

    static boolean isOpen(ExamClassProjection details) {
        return !AcademicErrors.isArchived(details.getYearStatus())
                && details.getExamStatus() == ExamStatus.OPEN
                && details.getClassStatus() == ExamClassStatus.OPEN;
    }


    // A teacher gets the same answer for a draft, for a class of somebody else and for one
    // that does not exist, so that nobody can find out which IDs exist

    static <T extends ExamClassProjection> T requireVisible(Optional<T> details, ExamActor actor) {

        if (actor.superAdmin()) {
            return details.orElseThrow(
                    () -> HrmsErrors.notFound("The class was not found in this exam."));
        }

        return details
                .filter(found -> found.getExamStatus() != ExamStatus.DRAFT)
                .orElseThrow(() -> refused(actor));
    }

    static ResponseStatusException refused(ExamActor actor) {

        log.warn("Exam access refused: no teacher of this class or subject. userId={}",
                actor.userId());
        return new ResponseStatusException(HttpStatus.FORBIDDEN,
                "You do not teach this class or subject in this exam.");
    }

    static void requireManager(ExamClassProjection details, ExamActor actor) {

        if (!managesClass(details, actor)) {
            log.warn("Exam access refused: not the class teacher. userId={}, examId={}, classId={}",
                    actor.userId(), details.getExamId(), details.getClassId());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the class teacher and the Super Admin can do this.");
        }
    }

    static void requireOpen(ExamClassProjection details, AcademicErrors errors) {

        if (AcademicErrors.isArchived(details.getYearStatus())) {
            throw errors.archived();
        }

        if (details.getExamStatus() == ExamStatus.DRAFT) {
            throw errors.conflict("This exam is not open yet.");
        }

        if (details.getClassStatus() == ExamClassStatus.LOCKED) {
            throw errors.conflict("The marks of this class are locked. "
                    + "Only the Super Admin can open them again.");
        }
    }
}
