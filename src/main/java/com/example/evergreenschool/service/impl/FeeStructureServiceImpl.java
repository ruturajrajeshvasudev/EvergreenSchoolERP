package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.FeeRecordStatus;
import com.example.evergreenschool.dto.ClassFeeStructuresResponse;
import com.example.evergreenschool.dto.CreateFeeStructureRequest;
import com.example.evergreenschool.dto.CreateFeeTypeRequest;
import com.example.evergreenschool.dto.FeeAmountRequest;
import com.example.evergreenschool.dto.FeeAmountResponse;
import com.example.evergreenschool.dto.FeeStructureResponse;
import com.example.evergreenschool.dto.FeeTypeResponse;
import com.example.evergreenschool.dto.UpdateFeeStructureRequest;
import com.example.evergreenschool.dto.UpdateFeeTypeRequest;
import com.example.evergreenschool.repository.FeeStructureRepository;
import com.example.evergreenschool.repository.FeeTypeRepository;
import com.example.evergreenschool.repository.StudentFeeRepository;
import com.example.evergreenschool.repository.projection.FeeClassStateProjection;
import com.example.evergreenschool.repository.projection.FeeStructureProjection;
import com.example.evergreenschool.repository.projection.FeeTypeProjection;
import com.example.evergreenschool.service.FeeStructureService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeeStructureServiceImpl implements FeeStructureService {

    private static final String DUPLICATE_TYPE =
            "This school already has a fee with this name. It may be inactive.";

    private static final String DUPLICATE_STRUCTURE =
            "The class already has a fee structure with this name. It may be inactive.";

    private final FeeTypeRepository feeTypeRepository;
    private final FeeStructureRepository structureRepository;
    private final StudentFeeRepository studentFeeRepository;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // FEE TYPES

    @Override
    public List<FeeTypeResponse> getFeeTypes(Long schoolId) {

        List<FeeTypeProjection> types = feeTypeRepository.findAllBySchoolId(schoolId);


        return types.stream()
                .map(type -> new FeeTypeResponse(
                        type.getId(),
                        type.getFeeName(),
                        type.getChargeFrequency(),
                        type.getStatus()
                ))
                .toList();
    }

    @Override
    @Transactional
    public void createFeeType(Long schoolId, Long userId, CreateFeeTypeRequest request) {

        try {

            int created = feeTypeRepository.create(
                    schoolId,
                    AcademicErrors.clean(request.feeName()),
                    request.chargeFrequency().name(),
                    userId
            );

            if (created == 0) {
                throw errors.schoolNotFound();
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE_TYPE);
        }

        log.info("Fee type created. schoolId={}, by={}", schoolId, userId);
    }

    @Override
    @Transactional
    public void updateFeeType(
            Long schoolId, Long userId, Long typeId, UpdateFeeTypeRequest request) {

        try {

            int updated = feeTypeRepository.update(
                    schoolId,
                    typeId,
                    AcademicErrors.clean(request.feeName()),
                    request.chargeFrequency().name(),
                    request.status().name(),
                    userId
            );

            if (updated == 0) {
                throw typeUpdateRefused(schoolId, typeId, request);
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE_TYPE);
        }

        log.info("Fee type updated. typeId={}, status={}, by={}",
                typeId, request.status(), userId);
    }

    private ResponseStatusException typeUpdateRefused(
            Long schoolId, Long typeId, UpdateFeeTypeRequest request) {

        return feeTypeRepository.findState(schoolId, typeId)
                .map(state -> errors.conflict(
                        request.status() == FeeRecordStatus.INACTIVE && state.getInUse() == 1
                                ? "This fee is used in a fee structure. Take it out there first."
                                : "Students were already charged this fee, so how often it is "
                                + "charged cannot be changed."))
                .orElseGet(() -> errors.notFound("The fee was not found."));
    }


    // STRUCTURES OF A YEAR

    @Override
    public List<ClassFeeStructuresResponse> getStructures(Long schoolId, Long yearId) {

        List<FeeStructureProjection> rows = structureRepository.findByYear(schoolId, yearId);

        if (rows.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        // The rows are sorted, so classes and structures keep that order
        Map<Long, List<FeeStructureProjection>> classes = rows.stream()
                .filter(row -> row.getClassId() != null)
                .collect(Collectors.groupingBy(
                        FeeStructureProjection::getClassId, LinkedHashMap::new, Collectors.toList()));

        return classes.values().stream()
                .map(this::toClass)
                .toList();
    }

    private ClassFeeStructuresResponse toClass(List<FeeStructureProjection> rows) {

        Map<Long, List<FeeStructureProjection>> structures = rows.stream()
                .filter(row -> row.getStructureId() != null)
                .collect(Collectors.groupingBy(
                        FeeStructureProjection::getStructureId, LinkedHashMap::new, Collectors.toList()));

        return new ClassFeeStructuresResponse(
                rows.getFirst().getClassId(),
                rows.getFirst().getClassName(),
                rows.getFirst().getSectionName(),
                structures.values().stream().map(this::toStructure).toList()
        );
    }

    private FeeStructureResponse toStructure(List<FeeStructureProjection> rows) {

        List<FeeAmountResponse> fees = rows.stream()
                .filter(row -> row.getFeeTypeId() != null)
                .map(row -> new FeeAmountResponse(
                        row.getFeeTypeId(),
                        row.getFeeName(),
                        row.getChargeFrequency(),
                        row.getAmount(),
                        row.getDueDate()
                ))
                .toList();

        return new FeeStructureResponse(
                rows.getFirst().getStructureId(),
                rows.getFirst().getStructureName(),
                rows.getFirst().getStatus(),
                fees.stream().map(FeeAmountResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                fees
        );
    }


    // CREATE: the same structure for one or more classes, all or nothing

    @Override
    @Transactional
    public void createStructures(
            Long schoolId, Long userId, CreateFeeStructureRequest request) {

        requireDifferentFees(request.fees());

        Set<Long> classIds = new TreeSet<>(request.classIds());
        String name = AcademicErrors.clean(request.structureName());

        try {

            int created = structureRepository.createForClasses(schoolId, classIds, name, userId);

            if (created < classIds.size()) {
                throw classesRefused(schoolId, classIds);
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE_STRUCTURE);
        }

        int fees = structureRepository.addFeesToNew(
                schoolId, classIds, name, jsonMapper.writeValueAsString(request.fees()), userId);

        if (fees < classIds.size() * request.fees().size()) {
            throw feeTypesRefused();
        }

        log.info("Fee structures created. schoolId={}, classes={}, by={}",
                schoolId, classIds, userId);
    }

    private ResponseStatusException classesRefused(Long schoolId, Set<Long> classIds) {

        List<FeeClassStateProjection> classes =
                structureRepository.findClassStates(schoolId, classIds);

        if (classes.size() < classIds.size()) {
            return errors.notFound("One or more classes were not found.");
        }

        return classes.stream().anyMatch(row -> AcademicErrors.isArchived(row.getYearStatus()))
                ? errors.archived()
                : errors.conflict("One or more classes are inactive.");
    }


    // UPDATE

    // READ_COMMITTED: with MySQL's default, two updates that both replace fees can lock
    // each other out, and one of them fails

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateStructure(
            Long schoolId, Long userId, Long structureId, UpdateFeeStructureRequest request) {

        Set<Long> typeIds = requireDifferentFees(request.fees());

        try {

            int updated = structureRepository.update(
                    schoolId,
                    structureId,
                    AcademicErrors.clean(request.structureName()),
                    request.status().name(),
                    userId
            );

            if (updated == 0) {
                throw structureRepository.findState(schoolId, structureId).isPresent()
                        ? errors.archived()
                        : errors.notFound("The fee structure was not found.");
            }

        } catch (DataIntegrityViolationException exception) {
            throw errors.duplicate(exception, DUPLICATE_STRUCTURE);
        }

        if (feeTypeRepository.countActive(schoolId, typeIds) < typeIds.size()) {
            throw feeTypesRefused();
        }

        structureRepository.deactivateOtherFees(structureId, typeIds, userId);
        structureRepository.saveFees(
                structureId, jsonMapper.writeValueAsString(request.fees()), userId);

        int changedStudentFees = Boolean.TRUE.equals(request.updateUnpaid())
                ? studentFeeRepository.updateUnpaid(structureId, userId)
                : 0;

        log.info("Fee structure updated. structureId={}, status={}, studentFeesChanged={}, by={}",
                structureId, request.status(), changedStudentFees, userId);
    }


    // HELPERS

    private Set<Long> requireDifferentFees(List<FeeAmountRequest> fees) {

        Set<Long> typeIds = fees.stream()
                .map(FeeAmountRequest::feeTypeId)
                .collect(Collectors.toSet());

        if (typeIds.size() < fees.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The same fee is in the list more than once.");
        }

        return typeIds;
    }

    private ResponseStatusException feeTypesRefused() {
        return errors.notFound("One or more fees were not found or are inactive.");
    }
}
