package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.ClassStudentsResponse;
import com.example.evergreenschool.dto.SubmitClassAttendanceRequest;
import com.example.evergreenschool.dto.SubmitClassAttendanceResponse;
import com.example.evergreenschool.security.AuthenticatedUser;

import java.time.LocalDate;

/**
 * Student attendance. Only the class teacher of a class can see and submit it.
 */
public interface ClassAttendanceService {

    // A null date means today

    ClassStudentsResponse getStudents(AuthenticatedUser actor, Long classId, LocalDate date);

    SubmitClassAttendanceResponse submit(
            AuthenticatedUser actor, Long classId, SubmitClassAttendanceRequest request);
}
