package com.example.evergreenschool.domain;

// How much of a fee structure a student already has

public enum FeeAssignmentStatus {

    NOT_ASSIGNED,

    // Some fees, for example because one was added to the structure later
    PARTLY_ASSIGNED,

    ASSIGNED
}
