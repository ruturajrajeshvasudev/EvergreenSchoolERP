package com.example.evergreenschool.service;


import com.example.evergreenschool.domain.FixedRole;
import com.example.evergreenschool.domain.SchoolSetupStatus;
import com.example.evergreenschool.dto.SchoolCreateRequest;
import com.example.evergreenschool.dto.SchoolResponse;
import com.example.evergreenschool.dto.SchoolUpdateRequest;
import com.example.evergreenschool.entity.School;
import com.example.evergreenschool.exception.DatabaseErrors;
import com.example.evergreenschool.exception.DuplicateResourceException;
import com.example.evergreenschool.exception.ResourceNotFoundException;
import com.example.evergreenschool.repository.SchoolRepository;
import com.example.evergreenschool.repository.SchoolRoleRepository;
import com.example.evergreenschool.repository.projection.SchoolSetupProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class SchoolService {

    private final SchoolRepository schoolRepository;
    private final SchoolRoleRepository schoolRoleRepository;
    private final SchoolAccessGuard schoolAccessGuard;

    public SchoolService(
            SchoolRepository schoolRepository,
            SchoolRoleRepository schoolRoleRepository,
            SchoolAccessGuard schoolAccessGuard) {
        this.schoolRepository = schoolRepository;
        this.schoolRoleRepository = schoolRoleRepository;
        this.schoolAccessGuard = schoolAccessGuard;
    }

    // Every school starts with the role of its head

    @Transactional
    public SchoolResponse createSchool(SchoolCreateRequest req, AuthenticatedUser actor) {

        School school = new School();
        applyUpdateFields(school, req.schoolName(), req.addressLine1(), req.addressLine2(),
                req.city(), req.state(), req.country(), req.pincode(), req.contactPerson(),
                req.contactNumber(), req.email(), req.website(), req.board(), req.schoolPackage(),
                req.activationStartDate(), req.activationEndDate(), req.status());

        School saved = saveSchool(school);
        schoolRoleRepository.createRole(
                saved.getId(), FixedRole.SUPER_ADMIN, true, actor.userId());

        log.info("School created. id={}, by={}", saved.getId(), actor.userId());
        return toResponse(saved);
    }

    public SchoolResponse getSchoolById(Long id, AuthenticatedUser user) {

        // Checked first, so a school user gets the same answer for another
        // school and for a school that does not exist, and IDs cannot be probed
        // The query below already tells the IT admin that a school is missing.
        if (!user.itAdmin()) {
            schoolAccessGuard.requireSchool(user, id);
        }

        return schoolRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("School not found with id: " + id));
    }

    public Page<SchoolResponse> getAllSchools(Pageable pageable) {
        Page<School> schools = schoolRepository.findAllBy(pageable);
        Map<Long, SchoolSetupStatus> statuses = setupStatuses(
                schools.map(School::getId).getContent());
        return schools.map(school -> toResponse(school, statuses.get(school.getId())));
    }

    @Transactional
    public SchoolResponse updateSchool(Long id, SchoolUpdateRequest req) {
        School school = schoolRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("School not found with id: " + id));

        applyUpdateFields(school, req.schoolName(), req.addressLine1(), req.addressLine2(),
                req.city(), req.state(), req.country(), req.pincode(), req.contactPerson(),
                req.contactNumber(), req.email(), req.website(), req.board(), req.schoolPackage(),
                req.activationStartDate(), req.activationEndDate(), req.status());

        School saved = saveSchool(school);
        log.info("School updated. id={}, status={}", id, saved.getStatus());
        return toResponse(saved);
    }

    @Transactional
    public void deleteSchool(Long id) {
        int updated = schoolRepository.softDeleteById(id);
        if (updated == 0) {
            throw new ResourceNotFoundException("School not found with id: " + id);
        }
        log.info("School deleted. id={}", id);
    }

    // The unique email in the database catches duplicates, so no extra
    // query is needed. It also covers the emails of deleted schools.
    private School saveSchool(School school) {
        try {
            return schoolRepository.saveAndFlush(school);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseErrors.isDuplicateEntry(ex)) {
                throw new DuplicateResourceException("Email already in use: " + school.getEmail());
            }
            throw ex;
        }
    }

    private void applyUpdateFields(
            School school,
            String schoolName,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String country,
            String pincode,
            String contactPerson,
            String contactNumber,
            String email,
            String website,
            String board,
            String schoolPackage,
            java.time.LocalDate startDate,
            java.time.LocalDate endDate,
            com.example.evergreenschool.domain.SchoolStatus status
    ) {
        school.setSchoolName(schoolName.trim());
        school.setAddressLine1(addressLine1.trim());
        school.setAddressLine2(addressLine2 != null ? addressLine2.trim() : null);
        school.setCity(city.trim());
        school.setState(state.trim());
        school.setCountry(country.trim());
        school.setPincode(pincode.trim());
        school.setContactPerson(contactPerson.trim());
        school.setContactNumber(contactNumber.trim());
        school.setEmail(email.trim().toLowerCase());
        school.setWebsite(website != null ? website.trim() : null);
        school.setBoard(board.trim());
        school.setSchoolPackage(schoolPackage.trim());
        school.setActivationStartDate(startDate);
        school.setActivationEndDate(endDate);
        school.setStatus(status);
    }

    private Map<Long, SchoolSetupStatus> setupStatuses(List<Long> schoolIds) {
        if (schoolIds.isEmpty()) {
            return Map.of();
        }
        return schoolRepository.findSetupStatuses(schoolIds).stream()
                .collect(Collectors.toMap(
                        SchoolSetupProjection::getSchoolId,
                        row -> SchoolSetupStatus.valueOf(row.getSetupStatus())));
    }

    private SchoolResponse toResponse(School school) {
        return toResponse(school, setupStatuses(List.of(school.getId())).get(school.getId()));
    }

    private SchoolResponse toResponse(School s, SchoolSetupStatus setupStatus) {        return new SchoolResponse(
                s.getId(),
                s.getSchoolId(),
                s.getSchoolName(),
                s.getAddressLine1(),
                s.getAddressLine2(),
                s.getCity(),
                s.getState(),
                s.getCountry(),
                s.getPincode(),
                s.getContactPerson(),
                s.getContactNumber(),
                s.getEmail(),
                s.getWebsite(),
                s.getBoard(),
                s.getSchoolPackage(),
                s.getActivationStartDate(),
                s.getActivationEndDate(),
                s.getStatus(),
                setupStatus,
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }
}

