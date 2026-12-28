package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class HrmsErrors {

    private HrmsErrors() {
    }

    static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    static ResponseStatusException schoolNotFound() {
        return notFound("The school was not found.");
    }


    // The IT admin belongs to no school, so has no leave or attendance

    static Long ownSchool(AuthenticatedUser actor) {

        if (actor.schoolId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Only the staff of a school can use this.");
        }

        return actor.schoolId();
    }


    // " Casual   leave " and "Casual leave" are the same name

    static String clean(String text) {
        return text.strip().replaceAll("\\s+", " ");
    }
}
