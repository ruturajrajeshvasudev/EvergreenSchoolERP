package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.dto.ClassTeacherOfResponse;
import com.example.evergreenschool.dto.TeacherResponse;
import com.example.evergreenschool.repository.projection.ExamClassProjection;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Parts that several answers of the Examination module have in common.
 */
final class ExamMapper {

    private ExamMapper() {
    }

    static ClassTeacherOfResponse classDetails(ExamClassProjection details) {
        return new ClassTeacherOfResponse(
                details.getClassId(),
                details.getClassName(),
                details.getSectionName(),
                details.getAcademicYearId(),
                details.getYearName());
    }

    static TeacherResponse classTeacher(ExamClassProjection details) {
        return teacher(
                details.getClassTeacherId(),
                details.getEmployeeCode(),
                details.getFirstName(),
                details.getLastName(),
                details.getTeacherStatus());
    }

    static TeacherResponse teacher(
            Long id, String employeeCode, String firstName, String lastName, UserStatus status) {

        return id == null ? null : new TeacherResponse(
                id, employeeCode, firstName, lastName, status == UserStatus.ACTIVE);
    }

    static String name(String... parts) {
        return Stream.of(parts)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(" "));
    }

    // 42.00 as 42, and 42.50 as 42.5

    static BigDecimal plain(BigDecimal number) {

        if (number == null) {
            return null;
        }

        BigDecimal plain = number.stripTrailingZeros();

        return plain.scale() < 0 ? plain.setScale(0) : plain;
    }
}
