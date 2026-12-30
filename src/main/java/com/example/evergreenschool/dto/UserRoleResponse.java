package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.FixedRole;
import com.fasterxml.jackson.annotation.JsonProperty;

public record UserRoleResponse(

        Long id,
        String roleName,
        String status

) {

    // Super Admin: only the IT admin can change the person who has it
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public boolean fixedRole() {
        return FixedRole.isSuperAdmin(roleName);
    }
}
