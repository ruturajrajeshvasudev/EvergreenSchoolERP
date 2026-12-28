package com.example.evergreenschool.domain;

public enum PromotionDecision {

    PROMOTE,

    // Only the Super Admin can decide this
    REPEAT,

    // The student becomes TRANSFERRED
    LEFT,

    // Finished the last class
    PASSED_OUT;

    // The student gets a class in the next year

    public boolean staysInSchool() {
        return this == PROMOTE || this == REPEAT;
    }
}
