package com.example.evergreenschool.domain;

// The promotion of one class. A class without a request has none of them.
public enum PromotionStatus {

    // Sent by the class teacher, nobody has moved yet
    REQUESTED,

    // Sent back by the Super Admin with a reason
    RETURNED,

    // Every student was moved
    APPROVED
}
