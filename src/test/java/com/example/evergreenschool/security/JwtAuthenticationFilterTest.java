package com.example.evergreenschool.security;

import com.example.evergreenschool.repository.SchoolRepository;
import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.repository.projection.AuthenticatedUserProjection;
import com.example.evergreenschool.service.CommonExceptionCaptureService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtAuthenticationFilterTest {

    private final SchoolRepository schools = mock(SchoolRepository.class);
    private final SchoolAccessGuard guard = new SchoolAccessGuard(schools);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void modulesOfAllRolesAddUp() throws Exception {
        assertEquals(
                Set.of("MODULE:STUDENT", "MODULE:FEES"),
                authorities(authenticate(
                        row("teacher", 1L, "FEES"),
                        row("teacher", 1L, "STUDENT"))));
    }

    @Test
    void aModuleKeyNeverMakesSomebodyItAdmin() throws Exception {
        assertEquals(Set.of("MODULE:IT_ADMIN"),
                authorities(authenticate(row("teacher", 1L, "IT_ADMIN"))));
    }

    @Test
    void userWithoutRoleGetsNoAuthorities() throws Exception {
        assertEquals(Set.of(),
                authorities(authenticate(row("teacher", 1L, null))));
    }

    @Test
    void purchasedHrmsMakesAnEmployeeButNotHr() throws Exception {
        assertEquals(Set.of("SCHOOL_HAS:HRMS"),
                authorities(authenticate(row("teacher", 1L, null, 1, 0))));
    }

    @Test
    void superAdminIsKnownWithAndWithoutModules() throws Exception {
        assertEquals(Set.of("SUPER_ADMIN"),
                authorities(authenticate(row("head", 1L, null, 0, 1))));

        SecurityContextHolder.clearContext();

        // The second role of the same person does not take the first one away
        assertEquals(Set.of("SUPER_ADMIN", "MODULE:FEES", "MODULE:STUDENT"),
                authorities(authenticate(
                        row("head", 1L, "FEES", 0, 1),
                        row("head", 1L, "STUDENT", 0, 0))));
    }

    @Test
    void aModuleKeyNeverMakesSomebodySuperAdmin() throws Exception {
        assertEquals(Set.of("MODULE:SUPER_ADMIN"),
                authorities(authenticate(row("teacher", 1L, "SUPER_ADMIN"))));
    }

    @Test
    void onlyRootWithoutSchoolIsItAdmin() throws Exception {
        assertEquals(Set.of("IT_ADMIN"),
                authorities(authenticate(row("root", null, null))));

        SecurityContextHolder.clearContext();

        assertEquals(Set.of(),
                authorities(authenticate(row("someone", null, null))));
    }

    @Test
    void inactiveUserOrSchoolIsNotAuthenticated() throws Exception {
        assertNull(authenticate());
    }

    @Test
    void itAdminGets404ForADeletedOrUnknownSchool() {
        var itAdmin = new AuthenticatedUser(1L, "root", null, true);
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> guard.requireSchool(itAdmin, 2L)).getStatusCode().value());
    }

    @Test
    void guardAllowsOnlyOwnSchoolExceptForItAdmin() {
        var schoolUser = new AuthenticatedUser(1L, "teacher", 1L, false);
        var noSchoolUser = new AuthenticatedUser(2L, "someone", null, false);
        var itAdmin = new AuthenticatedUser(3L, "root", null, true);

        assertDoesNotThrow(() -> guard.requireSchool(schoolUser, 1L));
        when(schools.existsById(2L)).thenReturn(true);
        assertDoesNotThrow(() -> guard.requireSchool(itAdmin, 2L));
        assertThrows(AccessDeniedException.class,
                () -> guard.requireSchool(schoolUser, 2L));
        assertThrows(AccessDeniedException.class,
                () -> guard.requireSchool(noSchoolUser, 1L));
        assertThrows(AccessDeniedException.class,
                () -> guard.requireSchool(noSchoolUser, null));
    }

    private Authentication authenticate(
            AuthenticatedUserProjection... rows) throws Exception {

        JwtService jwtService = mock(JwtService.class);
        UserRepository userRepository = mock(UserRepository.class);
        when(jwtService.readAccessToken("token")).thenReturn(new JwtService.AccessToken(1L, 3L));
        when(userRepository.findAuthenticatedUser(1L, 3L)).thenReturn(List.of(rows));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/modules");
        request.addHeader("Authorization", "Bearer token");

        new JwtAuthenticationFilter(
                jwtService, userRepository, mock(CommonExceptionCaptureService.class),
                new ApiRateLimiter(RateLimitTest.LIMITS))
                .doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        return SecurityContextHolder.getContext().getAuthentication();
    }

    private static Set<String> authorities(Authentication auth) {
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }

    private static AuthenticatedUserProjection row(
            String username, Long schoolId, String moduleKey) {
        return row(username, schoolId, moduleKey, 0, 0);
    }

    private static AuthenticatedUserProjection row(
            String username, Long schoolId, String moduleKey, int hrmsEnabled, int superAdmin) {

        return new AuthenticatedUserProjection() {
            public Long getUserId() { return 1L; }
            public String getUsername() { return username; }
            public Long getSchoolId() { return schoolId; }
            public String getModuleKey() { return moduleKey; }
            public Integer getHrmsEnabled() { return hrmsEnabled; }
            public Integer getTimetableEnabled() { return 0; }
            public Integer getExaminationEnabled() { return 0; }
            public Integer getSuperAdmin() { return superAdmin; }
            public Integer getMustChangePassword() { return 0; }
        };
    }
}
