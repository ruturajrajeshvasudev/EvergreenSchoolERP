package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.FeeAssignmentStatus;
import com.example.evergreenschool.domain.FeeRecordStatus;
import com.example.evergreenschool.domain.StudentFeeStatus;
import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.dto.EligibleStudentResponse;
import com.example.evergreenschool.dto.FeeAssignmentRequest;
import com.example.evergreenschool.dto.FeeAssignmentResponse;
import com.example.evergreenschool.dto.FeePaymentResponse;
import com.example.evergreenschool.dto.StudentDuesResponse;
import com.example.evergreenschool.dto.StudentFeeAccountResponse;
import com.example.evergreenschool.dto.StudentFeeResponse;
import com.example.evergreenschool.dto.UpdateStudentFeeRequest;
import com.example.evergreenschool.repository.FeePaymentRepository;
import com.example.evergreenschool.repository.FeeStructureRepository;
import com.example.evergreenschool.repository.StudentFeeRepository;
import com.example.evergreenschool.repository.projection.EligibleStudentProjection;
import com.example.evergreenschool.repository.projection.FeePaymentProjection;
import com.example.evergreenschool.repository.projection.FeeStructureStateProjection;
import com.example.evergreenschool.repository.projection.StudentDuesProjection;
import com.example.evergreenschool.repository.projection.StudentFeeProjection;
import com.example.evergreenschool.repository.projection.StudentFeeStateProjection;
import com.example.evergreenschool.service.StudentFeeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StudentFeeServiceImpl implements StudentFeeService {

    // How many student IDs an error message names
    private static final int NAMED_IDS = 10;

    private final StudentFeeRepository studentFeeRepository;
    private final FeeStructureRepository structureRepository;
    private final FeePaymentRepository paymentRepository;
    private final AcademicErrors errors;


    // WHO CAN GET A FEE STRUCTURE

    @Override
    public List<EligibleStudentResponse> getEligibleStudents(
            Long schoolId, Long structureId) {

        List<EligibleStudentProjection> students =
                studentFeeRepository.findEligibleStudents(schoolId, structureId);

        // Extra query only when there is nothing to return
        if (students.isEmpty()
                && structureRepository.findState(schoolId, structureId).isEmpty()) {
            throw structureNotFound();
        }

        return students.stream()
                .map(student -> new EligibleStudentResponse(
                        student.getStudentId(),
                        student.getAdmissionNumber(),
                        student.getFirstName(),
                        student.getMiddleName(),
                        student.getLastName(),
                        student.getSectionName(),
                        student.getRollNumber(),
                        assignmentStatus(student.getFeeCount(), student.getAssignedCount())
                ))
                .toList();
    }

    private static FeeAssignmentStatus assignmentStatus(int fees, int assigned) {

        if (assigned == 0) {
            return FeeAssignmentStatus.NOT_ASSIGNED;
        }

        return assigned < fees
                ? FeeAssignmentStatus.PARTLY_ASSIGNED
                : FeeAssignmentStatus.ASSIGNED;
    }


    // BULK ASSIGNMENT: all selected students or nobody

    // The structure and the students are locked before anything is counted. READ_COMMITTED:
    // a request that had to wait then sees what the other one saved.

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FeeAssignmentResponse assignFees(
            Long schoolId, Long userId, FeeAssignmentRequest request) {

        Set<Long> selected = new TreeSet<>(request.studentIds());
        Long structureId = request.feeStructureId();

        FeeStructureStateProjection structure = structureRepository
                .findStateAndLock(schoolId, structureId)
                .orElseThrow(this::structureNotFound);

        requireUsable(structure, request.academicYearId());

        requireEligible(selected, studentFeeRepository.lockEligible(
                schoolId, structure.getAcademicYearId(), structure.getClassId(), selected));

        int assigned = studentFeeRepository.countStudentsToCharge(structureId, selected);

        if (assigned > 0) {
            studentFeeRepository.chargeMissing(structureId, selected, userId);
        }

        log.info("Fees assigned. structureId={}, schoolId={}, selected={}, assigned={}, by={}",
                structureId, schoolId, selected.size(), assigned, userId);

        return new FeeAssignmentResponse(
                selected.size(),
                assigned,
                selected.size() - assigned,
                assigned > 0
                        ? "Fees assigned successfully."
                        : "All selected students already have these fees."
        );
    }

    private void requireUsable(FeeStructureStateProjection structure, Long academicYearId) {

        if (!structure.getAcademicYearId().equals(academicYearId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "This fee structure belongs to another academic year.");
        }

        if (AcademicErrors.isArchived(structure.getYearStatus())) {
            throw errors.archived();
        }

        if (structure.getStatus() == FeeRecordStatus.INACTIVE) {
            throw errors.conflict("This fee structure is inactive.");
        }

        if (structure.getClassStatus() == AcademicRecordStatus.INACTIVE) {
            throw errors.conflict("This class is inactive.");
        }
    }

    private void requireEligible(Set<Long> selected, List<Long> eligible) {

        if (eligible.size() == selected.size()) {
            return;
        }

        Set<Long> refused = new TreeSet<>(selected);
        eligible.forEach(refused::remove);

        String ids = refused.stream()
                .limit(NAMED_IDS)
                .map(String::valueOf)
                .collect(Collectors.joining(", "));

        log.warn("Fee assignment refused, students not eligible. count={}", refused.size());

        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Nothing was assigned. " + refused.size() + " of the selected students are not "
                        + "active students of this class and academic year. Student IDs: " + ids
                        + (refused.size() > NAMED_IDS ? ", ..." : "."));
    }


    // DUES OF ALL STUDENTS

    @Override
    public Page<StudentDuesResponse> getStudentDues(
            Long schoolId, Long yearId, Long classId,
            StudentStatus status, String search, boolean onlyDue, Pageable pageable) {

        Page<StudentDuesProjection> students = studentFeeRepository.findStudentDues(
                schoolId, yearId, classId, status == null ? null : status.name(),
                StudentServiceImpl.toLikePattern(search), onlyDue, pageable);


        return students.map(student -> new StudentDuesResponse(
                student.getStudentId(),
                student.getAdmissionNumber(),
                student.getFirstName(),
                student.getMiddleName(),
                student.getLastName(),
                student.getStatus(),
                student.getClassId(),
                student.getClassName(),
                student.getSectionName(),
                student.getTotalAmount(),
                student.getPaidAmount(),
                student.getTotalAmount().subtract(student.getPaidAmount()),
                student.getPreviousDues()
        ));
    }


    // ONE STUDENT

    // One transaction, so that a payment saved between the two queries cannot make
    // the fees and the payments differ
    @Override
    @Transactional(readOnly = true)
    public StudentFeeAccountResponse getStudentAccount(Long schoolId, Long studentId) {

        List<StudentFeeProjection> rows = studentFeeRepository.findByStudent(schoolId, studentId);

        if (rows.isEmpty()) {
            throw errors.notFound("The student was not found.");
        }

        BigDecimal total = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal previousDues = BigDecimal.ZERO;
        List<StudentFeeResponse> fees = new ArrayList<>();

        for (StudentFeeProjection row : rows) {

            // A student without fees
            if (row.getId() == null) {
                continue;
            }

            boolean active = row.getStatus() == StudentFeeStatus.ACTIVE;
            BigDecimal due = active
                    ? row.getAmount().subtract(row.getPaidAmount())
                    : BigDecimal.ZERO;

            if (active) {
                total = total.add(row.getAmount());
                paid = paid.add(row.getPaidAmount());
            }

            if (row.getPreviousYear() == 1) {
                previousDues = previousDues.add(due);
            }

            fees.add(toFee(row, due));
        }

        // A student without fees has no payments
        List<FeePaymentResponse> payments = fees.isEmpty()
                ? List.of()
                : paymentRepository.findByStudent(schoolId, studentId).stream()
                .map(this::toPayment)
                .toList();

        StudentFeeProjection student = rows.getFirst();

        return new StudentFeeAccountResponse(
                student.getStudentId(),
                student.getAdmissionNumber(),
                student.getFirstName(),
                student.getMiddleName(),
                student.getLastName(),
                total,
                paid,
                total.subtract(paid),
                previousDues,
                fees,
                payments
        );
    }

    private StudentFeeResponse toFee(StudentFeeProjection row, BigDecimal due) {

        return new StudentFeeResponse(
                row.getId(),
                row.getAcademicYearId(),
                row.getYearName(),
                row.getChargePeriod(),
                row.getFeeStructureId(),
                row.getFeeTypeId(),
                row.getFeeName(),
                row.getStructureAmount(),
                row.getAmount(),
                row.getPaidAmount(),
                due,
                row.getDueDate(),
                row.getNote(),
                row.getStatus()
        );
    }

    private FeePaymentResponse toPayment(FeePaymentProjection row) {

        return new FeePaymentResponse(
                row.getId(),
                row.getReceiptNumber(),
                row.getStudentFeeId(),
                row.getFeeName(),
                row.getChargePeriod(),
                row.getAcademicYearId(),
                row.getYearName(),
                row.getAmount(),
                row.getPaymentDate(),
                row.getPaymentMode(),
                row.getReferenceNumber()
        );
    }


    // CORRECT OR CANCEL ONE FEE OF ONE STUDENT

    @Override
    @Transactional
    public void updateStudentFee(
            Long schoolId, Long userId, Long studentFeeId, UpdateStudentFeeRequest request) {

        String note = request.note() == null || request.note().isBlank()
                ? null
                : AcademicErrors.clean(request.note());

        int updated = studentFeeRepository.update(
                schoolId, studentFeeId, request.amount(), request.dueDate(),
                request.status().name(), note, userId);

        if (updated == 0) {
            throw feeUpdateRefused(schoolId, studentFeeId, request);
        }

        log.info("Student fee updated. studentFeeId={}, status={}, by={}",
                studentFeeId, request.status(), userId);
    }

    private ResponseStatusException feeUpdateRefused(
            Long schoolId, Long studentFeeId, UpdateStudentFeeRequest request) {

        List<StudentFeeStateProjection> found =
                studentFeeRepository.findStates(schoolId, null, List.of(studentFeeId));

        if (found.isEmpty()) {
            return errors.notFound("The fee of the student was not found.");
        }

        BigDecimal paid = found.getFirst().getPaidAmount();

        if (request.status() == StudentFeeStatus.CANCELLED && paid.signum() > 0) {
            return errors.conflict("This fee has payments and cannot be cancelled.");
        }

        if (request.amount().compareTo(paid) < 0) {
            return errors.conflict("The amount cannot be less than what was already paid.");
        }

        return new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Please enter a note with the reason for this change.");
    }


    private ResponseStatusException structureNotFound() {
        return errors.notFound("The fee structure was not found.");
    }
}
