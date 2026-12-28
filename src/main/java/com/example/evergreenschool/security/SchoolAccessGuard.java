package com.example.evergreenschool.security;

import com.example.evergreenschool.repository.SchoolRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Checks a school ID that came from the request against the logged-in user's
 * own school, which was read from the database when the token was checked.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchoolAccessGuard {

    private final SchoolRepository schoolRepository;

    public void requireSchool(AuthenticatedUser user, Long requestedSchoolId) {

        // The IT admin may use every school, so only here a school can be missing or
        // deleted. The school of everybody else was checked together with the token.
        // So services never need to ask whether the school exists.
        if (user.itAdmin()) {
            if (requestedSchoolId == null || !schoolRepository.existsById(requestedSchoolId)) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "The school was not found.");
            }

            return;
        }

        if (user.schoolId() == null
                || !user.schoolId().equals(requestedSchoolId)) {

            log.warn(
                    "Cross-school access denied. userId={}, requestedSchoolId={}",
                    user.userId(), requestedSchoolId
            );

            throw new AccessDeniedException("Access denied");
        }
    }
}
