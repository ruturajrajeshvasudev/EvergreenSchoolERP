package com.example.evergreenschool.security;

public record AuthenticatedUser(

        Long userId,

        String username,

        Long schoolId,

        boolean itAdmin

) {

    public static final String IT_ADMIN_USERNAME = "root";

    public static boolean isItAdmin(String username, Long schoolId) {

        return schoolId == null && IT_ADMIN_USERNAME.equals(username);
    }
}
