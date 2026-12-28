package com.example.evergreenschool.dto;

import java.util.List;

public record ClassFeeStructuresResponse(

        Long classId,
        String className,
        String sectionName,
        // Empty when nothing was set for the class yet
        List<FeeStructureResponse> structures

) {
}
