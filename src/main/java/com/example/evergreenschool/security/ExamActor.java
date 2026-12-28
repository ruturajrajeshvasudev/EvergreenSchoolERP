package com.example.evergreenschool.security;

import org.springframework.security.core.Authentication;

/**
 * Who uses the exams or the promotion of classes. The Super Admin, and the IT admin, may do
 * more than a class teacher.
 */
public record ExamActor(Long userId, boolean superAdmin) {

    public static ExamActor from(AuthenticatedUser user, Authentication login) {

        return new ExamActor(user.userId(), login.getAuthorities().stream()
                .anyMatch(authority -> "SUPER_ADMIN".equals(authority.getAuthority())
                        || "IT_ADMIN".equals(authority.getAuthority())));
    }
}
