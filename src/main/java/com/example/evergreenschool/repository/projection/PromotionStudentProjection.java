package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.PromotionDecision;

public interface PromotionStudentProjection {

    Long getStudentId();

    String getAdmissionNumber();

    String getRollNumber();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    PromotionDecision getDecision();

    Long getNextClassId();

    // The class in the next year, if the student has one already
    Long getNewClassId();
}
