package com.example.evergreenschool.domain;

/**
 * The only role that is the same in every school. It is the first role of a
 * school, belongs to its head, and cannot be renamed or switched off. All other
 * roles are made by the schools themselves.
 */
public final class FixedRole {

    public static final String SUPER_ADMIN = "Super Admin";

    private FixedRole() {
    }

    // The database ignores upper and lower case in role names too

    public static boolean isSuperAdmin(String roleName) {
        return SUPER_ADMIN.equalsIgnoreCase(roleName);
    }
}
