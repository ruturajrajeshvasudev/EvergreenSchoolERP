package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.AcademicOptionsResponse;
import com.example.evergreenschool.dto.AcademicOptionsResponse.ClassOption;
import com.example.evergreenschool.dto.AcademicOptionsResponse.YearOption;
import com.example.evergreenschool.dto.AcademicSummaryResponse;
import com.example.evergreenschool.dto.AcademicYearResponse;
import com.example.evergreenschool.repository.AcademicYearRepository;
import com.example.evergreenschool.repository.projection.AcademicOptionProjection;
import com.example.evergreenschool.service.AcademicYearService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AcademicYearServiceImpl implements AcademicYearService {

    private final AcademicYearRepository repository;
    private final AcademicErrors errors;


    // ALL YEARS OF THE SCHOOL

    @Override
    public List<AcademicYearResponse> getYears(Long schoolId) {

        List<AcademicYearResponse> years = repository.findAllBySchoolId(schoolId)
                .stream()
                .map(year -> new AcademicYearResponse(
                        year.getId(),
                        year.getYearName(),
                        year.getYearLabel(),
                        year.getStartDate(),
                        year.getEndDate(),
                        year.getStatus()
                ))
                .toList();


        return years;
    }


    // COUNTS FOR THE CARDS

    @Override
    public AcademicSummaryResponse getSummary(Long schoolId, Long yearId) {

        return repository.findSummary(schoolId, yearId)
                .map(summary -> new AcademicSummaryResponse(
                        summary.getAcademicYearId(),
                        summary.getYearName(),
                        summary.getYearStatus(),
                        summary.getClassCount(),
                        summary.getSectionCount(),
                        summary.getSubjectCount()
                ))
                .orElseThrow(() -> errors.yearNotFound(yearId));
    }


    // YEAR SELECTOR, CLASS DROPDOWN

    @Override
    public AcademicOptionsResponse getOptions(Long schoolId, Long yearId) {

        Long selectedYearId = null;
        Map<Long, YearOption> years = new LinkedHashMap<>();
        List<ClassOption> classes = new ArrayList<>();

        for (AcademicOptionProjection row : repository.findOptions(schoolId, yearId)) {

            years.computeIfAbsent(row.getYearId(), id -> new YearOption(
                    id, row.getYearName(), row.getYearStatus()));

            if (row.getSelected() == 1) {
                selectedYearId = row.getYearId();
            }

            if (row.getClassId() != null) {
                classes.add(new ClassOption(
                        row.getClassId(), row.getClassName(), row.getSectionName()));
            }
        }

        if (selectedYearId == null) {
            throw errors.yearNotFound(yearId);
        }

        return new AcademicOptionsResponse(
                selectedYearId,
                List.copyOf(years.values()),
                List.copyOf(classes)
        );
    }
}
