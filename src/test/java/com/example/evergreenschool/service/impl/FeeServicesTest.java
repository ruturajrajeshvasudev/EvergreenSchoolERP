package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.FeeRecordStatus;
import com.example.evergreenschool.domain.PaymentMode;
import com.example.evergreenschool.domain.StudentFeeStatus;
import com.example.evergreenschool.dto.CreateFeePaymentRequest;
import com.example.evergreenschool.dto.FeeAmountRequest;
import com.example.evergreenschool.dto.FeeAssignmentRequest;
import com.example.evergreenschool.dto.FeeAssignmentResponse;
import com.example.evergreenschool.dto.FeePaymentItemRequest;
import com.example.evergreenschool.dto.UpdateFeeStructureRequest;
import com.example.evergreenschool.repository.AcademicYearRepository;
import com.example.evergreenschool.repository.FeePaymentRepository;
import com.example.evergreenschool.repository.FeeStructureRepository;
import com.example.evergreenschool.repository.FeeTypeRepository;
import com.example.evergreenschool.repository.StudentFeeRepository;
import com.example.evergreenschool.repository.projection.FeeStructureStateProjection;
import com.example.evergreenschool.repository.projection.StudentFeeStateProjection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Unstubbed repository calls answer 0 or empty: nothing was saved or found

class FeeServicesTest {

    private static final long SCHOOL = 1L, USER = 9L, STRUCTURE = 20L, YEAR = 3L, CLASS = 5L;
    private static final LocalDate DAY = LocalDate.of(2026, 6, 30);

    private final StudentFeeRepository studentFees = mock(StudentFeeRepository.class);
    private final FeeStructureRepository structures = mock(FeeStructureRepository.class);
    private final FeeTypeRepository types = mock(FeeTypeRepository.class);
    private final FeePaymentRepository payments = mock(FeePaymentRepository.class);

    private final AcademicErrors errors =
            new AcademicErrors(mock(AcademicYearRepository.class));
    private final JsonMapper json = JsonMapper.builder().build();

    private final StudentFeeServiceImpl assignment =
            new StudentFeeServiceImpl(studentFees, structures, payments, errors);
    private final FeeStructureServiceImpl setup =
            new FeeStructureServiceImpl(types, structures, studentFees, errors, json);
    private final FeePaymentServiceImpl cashier =
            new FeePaymentServiceImpl(payments, studentFees, errors, json);


    @Test
    void assignmentCountsDifferentStudents() {
        structure(AcademicYearStatus.CURRENT, FeeRecordStatus.ACTIVE, AcademicRecordStatus.ACTIVE);
        Set<Long> selected = Set.of(50L, 51L, 52L);
        when(studentFees.lockEligible(SCHOOL, YEAR, CLASS, selected)).thenReturn(List.of(50L, 51L, 52L));
        when(studentFees.countStudentsToCharge(STRUCTURE, selected)).thenReturn(2);

        FeeAssignmentResponse answer = assign(YEAR, 52L, 50L, 51L, 50L);

        assertEquals(3, answer.totalSelected());
        assertEquals(2, answer.successfullyAssigned());
        assertEquals(1, answer.alreadyAssigned());
        verify(studentFees).chargeMissing(STRUCTURE, selected, USER);
    }

    @Test
    void nothingIsInsertedWhenAllHaveTheFees() {
        structure(AcademicYearStatus.CURRENT, FeeRecordStatus.ACTIVE, AcademicRecordStatus.ACTIVE);
        when(studentFees.lockEligible(SCHOOL, YEAR, CLASS, Set.of(50L))).thenReturn(List.of(50L));

        assertEquals(1, assign(YEAR, 50L).alreadyAssigned());
        verify(studentFees, never()).chargeMissing(anyLong(), any(), anyLong());
    }

    @Test
    void oneStudentWhoIsNotEligibleStopsTheWholeRequest() {
        structure(AcademicYearStatus.CURRENT, FeeRecordStatus.ACTIVE, AcademicRecordStatus.ACTIVE);
        when(studentFees.lockEligible(SCHOOL, YEAR, CLASS, Set.of(50L, 51L))).thenReturn(List.of(50L));

        assertTrue(assertStatus(400, () -> assign(YEAR, 50L, 51L)).endsWith("Student IDs: 51."));
        verify(studentFees, never()).chargeMissing(anyLong(), any(), anyLong());
    }

    @Test
    void refusedStructureIsExplained() {
        Executable assign = () -> assign(YEAR, 50L);

        assertEquals("The fee structure was not found.", assertStatus(404, assign));

        structure(AcademicYearStatus.CURRENT, FeeRecordStatus.INACTIVE, AcademicRecordStatus.ACTIVE);
        assertEquals("This fee structure is inactive.", assertStatus(409, assign));
        assertEquals("This fee structure belongs to another academic year.",
                assertStatus(400, () -> assign(YEAR + 1, 50L)));

        structure(AcademicYearStatus.CURRENT, FeeRecordStatus.ACTIVE, AcademicRecordStatus.INACTIVE);
        assertEquals("This class is inactive.", assertStatus(409, assign));

        structure(AcademicYearStatus.ARCHIVED, FeeRecordStatus.ACTIVE, AcademicRecordStatus.ACTIVE);
        assertEquals("This academic year is archived and cannot be changed.", assertStatus(409, assign));

        verifyNoInteractions(studentFees);
    }

    @Test
    void studentFeesChangeOnlyWhenAsked() {
        when(structures.update(SCHOOL, STRUCTURE, "Class 5 fees", "ACTIVE", USER)).thenReturn(1);
        when(types.countActive(SCHOOL, Set.of(7L))).thenReturn(1);

        setup.updateStructure(SCHOOL, USER, STRUCTURE, change(null, 7L));
        verify(studentFees, never()).updateUnpaid(anyLong(), anyLong());

        setup.updateStructure(SCHOOL, USER, STRUCTURE, change(true, 7L));
        verify(studentFees).updateUnpaid(STRUCTURE, USER);
    }

    @Test
    void sameFeeTwiceIsRefusedBeforeAnyQuery() {
        assertStatus(400, () -> setup.updateStructure(SCHOOL, USER, STRUCTURE, change(null, 7L, 7L)));
        assertStatus(400, () -> pay(70L, 70L));
        verifyNoInteractions(structures, types, studentFees, payments);
    }

    @Test
    void refusedPaymentTakesNoReceiptNumber() {
        Executable pay = () -> pay(70L);

        assertEquals("One or more fees of this student were not found.", assertStatus(404, pay));

        StudentFeeStateProjection fee = mock(StudentFeeStateProjection.class);
        when(studentFees.findStates(SCHOOL, 50L, Set.of(70L))).thenReturn(List.of(fee));
        when(fee.getStatus()).thenReturn(StudentFeeStatus.CANCELLED);
        assertEquals("One or more of these fees are cancelled.", assertStatus(409, pay));
        when(fee.getStatus()).thenReturn(StudentFeeStatus.ACTIVE);
        assertEquals("The payment is more than the balance of a fee.", assertStatus(409, pay));

        verifyNoInteractions(payments);
    }

    @Test
    void paymentNeedsACurrentYear() {
        when(studentFees.addPayment(anyLong(), anyLong(), anyString(), anyLong())).thenReturn(1);

        assertEquals("No current academic year is set for this school.",
                assertStatus(409, () -> pay(70L)));
    }


    private void structure(
            AcademicYearStatus year, FeeRecordStatus status, AcademicRecordStatus schoolClass) {

        FeeStructureStateProjection state = mock(FeeStructureStateProjection.class);
        when(state.getAcademicYearId()).thenReturn(YEAR);
        when(state.getClassId()).thenReturn(CLASS);
        when(state.getYearStatus()).thenReturn(year);
        when(state.getStatus()).thenReturn(status);
        when(state.getClassStatus()).thenReturn(schoolClass);
        when(structures.findStateAndLock(SCHOOL, STRUCTURE)).thenReturn(Optional.of(state));
    }

    private FeeAssignmentResponse assign(long yearId, Long... studentIds) {
        return assignment.assignFees(SCHOOL, USER,
                new FeeAssignmentRequest(List.of(studentIds), yearId, STRUCTURE));
    }

    private static UpdateFeeStructureRequest change(Boolean updateUnpaid, Long... typeIds) {
        return new UpdateFeeStructureRequest("Class  5 fees", FeeRecordStatus.ACTIVE,
                List.of(typeIds).stream()
                        .map(id -> new FeeAmountRequest(id, BigDecimal.TEN, DAY))
                        .toList(),
                updateUnpaid);
    }

    private void pay(Long... feeIds) {
        cashier.recordPayment(SCHOOL, USER, new CreateFeePaymentRequest(
                50L, DAY, PaymentMode.CASH, null,
                List.of(feeIds).stream()
                        .map(id -> new FeePaymentItemRequest(id, BigDecimal.TEN))
                        .toList()));
    }

    private static String assertStatus(int status, Executable call) {
        ResponseStatusException refused = assertThrows(ResponseStatusException.class, call);
        assertEquals(status, refused.getStatusCode().value());
        return refused.getReason();
    }
}
