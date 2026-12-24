package com.example.evergreenschool.service;


import com.example.evergreenschool.dto.SchoolCreateRequest;
import com.example.evergreenschool.dto.SchoolResponse;
import com.example.evergreenschool.dto.SchoolUpdateRequest;
import com.example.evergreenschool.entity.School;
import com.example.evergreenschool.repository.SchoolRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.evergreenschool.exception.DuplicateResourceException;
import com.example.evergreenschool.exception.ResourceNotFoundException;

@Service
@Transactional(readOnly = true)
public class SchoolService {

    private final SchoolRepository schoolRepository;

    public SchoolService(SchoolRepository schoolRepository) {
        this.schoolRepository = schoolRepository;
    }

    @Transactional
    public SchoolResponse createSchool(SchoolCreateRequest req) {
        if (schoolRepository.existsBySchoolId(req.schoolId())) {
            throw new DuplicateResourceException("School ID already exists: " + req.schoolId());
        }
        if (schoolRepository.existsByEmail(req.email())) {
            throw new DuplicateResourceException("Email already in use: " + req.email());
        }

        School school = new School();
        school.setSchoolId(req.schoolId().trim());
        applyUpdateFields(school, req.schoolName(), req.addressLine1(), req.addressLine2(),
                req.city(), req.state(), req.country(), req.pincode(), req.contactPerson(),
                req.contactNumber(), req.email(), req.website(), req.board(), req.schoolPackage(),
                req.activationStartDate(), req.activationEndDate(), req.status());

        School saved = schoolRepository.save(school);
        return toResponse(saved);
    }

    public SchoolResponse getSchoolById(Long id) {
        School school = schoolRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("School not found with id: " + id));
        return toResponse(school);
    }

    public Page<SchoolResponse> getAllSchools(Pageable pageable) {
        return schoolRepository.findAllBy(pageable).map(this::toResponse);
    }

    @Transactional
    public SchoolResponse updateSchool(Long id, SchoolUpdateRequest req) {
        School school = schoolRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("School not found with id: " + id));

        if (schoolRepository.existsByEmailAndIdNot(req.email(), id)) {
            throw new DuplicateResourceException("Email already in use: " + req.email());
        }

        applyUpdateFields(school, req.schoolName(), req.addressLine1(), req.addressLine2(),
                req.city(), req.state(), req.country(), req.pincode(), req.contactPerson(),
                req.contactNumber(), req.email(), req.website(), req.board(), req.schoolPackage(),
                req.activationStartDate(), req.activationEndDate(), req.status());

        return toResponse(school); // Dirty checking inside @Transactional
    }

    @Transactional
    public void deleteSchool(Long id) {
        int updated = schoolRepository.softDeleteById(id);
        if (updated == 0) {
            throw new ResourceNotFoundException("School not found with id: " + id);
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

    private SchoolResponse toResponse(School s) {
        return new SchoolResponse(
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
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }
}

