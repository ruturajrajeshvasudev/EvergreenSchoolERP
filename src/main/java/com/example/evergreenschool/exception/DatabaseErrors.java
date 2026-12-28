package com.example.evergreenschool.exception;

import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

public final class DatabaseErrors {

    private static final int MYSQL_DUPLICATE_ENTRY = 1062;

    private DatabaseErrors() {
    }

    public static boolean isDuplicateEntry(DataIntegrityViolationException exception) {

        return exception.getMostSpecificCause() instanceof SQLException sqlException
                && sqlException.getErrorCode() == MYSQL_DUPLICATE_ENTRY;
    }
}
