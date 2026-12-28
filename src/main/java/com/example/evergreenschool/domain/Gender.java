package com.example.evergreenschool.domain;

public enum Gender {

    MALE,
    FEMALE,
    OTHER,

    // Only for accounts created before gender was recorded, and the IT admin
    NOT_SPECIFIED
}
