package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.ClassFeeStructuresResponse;
import com.example.evergreenschool.dto.CreateFeeStructureRequest;
import com.example.evergreenschool.dto.CreateFeeTypeRequest;
import com.example.evergreenschool.dto.FeeTypeResponse;
import com.example.evergreenschool.dto.UpdateFeeStructureRequest;
import com.example.evergreenschool.dto.UpdateFeeTypeRequest;

import java.util.List;

public interface FeeStructureService {

    List<FeeTypeResponse> getFeeTypes(Long schoolId);

    void createFeeType(Long schoolId, Long userId, CreateFeeTypeRequest request);

    void updateFeeType(Long schoolId, Long userId, Long typeId, UpdateFeeTypeRequest request);

    // No yearId means the current year

    List<ClassFeeStructuresResponse> getStructures(Long schoolId, Long yearId);

    void createStructures(Long schoolId, Long userId, CreateFeeStructureRequest request);

    void updateStructure(
            Long schoolId, Long userId, Long structureId, UpdateFeeStructureRequest request);
}
